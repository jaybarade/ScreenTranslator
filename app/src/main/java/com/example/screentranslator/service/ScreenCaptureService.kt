package com.example.screentranslator.service

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.util.Log
import android.view.*
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import com.example.screentranslator.databinding.PopupBinding
import com.example.screentranslator.overlay.*
import com.example.screentranslator.translator.TranslationManager
import kotlinx.coroutines.*

class ScreenCaptureService : Service() {
    companion object {
        var running = false
            private set
        const val CODE = "code"
        const val DATA = "data"
        private const val STOP = "stop"
    }

    private val scope = MainScope()
    private val handler = Handler(Looper.getMainLooper())
    private val manager = TranslationManager()
    private lateinit var windows: WindowManager
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var bubble: FloatingBubbleView? = null
    private var selection: View? = null
    private var popup: View? = null
    private var job: Job? = null
    private var busy = false
    private val timeout = Runnable { finishCapture(); toast("Capture failed. Tap again.") }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { stopSelf(); return START_NOT_STICKY }
        if (projection != null) return START_NOT_STICKY
        val data = intent?.let { IntentCompat.getParcelableExtra(it, DATA, Intent::class.java) }
        if (data == null) { stopSelf(); return START_NOT_STICKY }
        try {
            showNotification()
            windows = getSystemService(WindowManager::class.java)
            val media = getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(intent.getIntExtra(CODE, 0), data) ?: error("No projection")
            projection = media
            media.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() = stopSelf()
            }, handler)
            val size = screenSize()
            display = media.createVirtualDisplay(
                "translator", size.x, size.y, resources.displayMetrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, handler
            )
            bubble = FloatingBubbleView(this, windows, ::capture, ::stopSelf)
                .also { windows.addView(it, it.params) }
            running = true
        } catch (e: Exception) {
            Log.e("Translator", "Start failed", e)
            toast("Could not start: ${e.message}")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun showNotification() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("capture", "Screen capture", NotificationManager.IMPORTANCE_LOW)
        )
        val stop = PendingIntent.getService(
            this, 0, Intent(this, javaClass).setAction(STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, "capture")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Screen translator is active")
            .setContentText("Tap the bubble to scan the screen")
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
        ServiceCompat.startForeground(this, 1, notification, type)
    }

    @Suppress("DEPRECATION")
    private fun screenSize(): Point = if (Build.VERSION.SDK_INT >= 30) {
        windows.maximumWindowMetrics.bounds.let { Point(it.width(), it.height()) }
    } else Point().also { windows.defaultDisplay.getRealSize(it) }

    private fun capture() {
        if (busy) return
        busy = true
        clearResults()
        bubble?.visibility = View.INVISIBLE
        handler.postDelayed(timeout, 3000)
        // Let our own overlays disappear before mirroring a frame.
        handler.postDelayed({
            val virtual = display ?: return@postDelayed
            val size = screenSize()
            val images = ImageReader.newInstance(size.x, size.y, PixelFormat.RGBA_8888, 2)
            reader = images
            images.setOnImageAvailableListener({ source ->
                val image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
                val bitmap = image.use {
                    val plane = it.planes[0]
                    val padded = Bitmap.createBitmap(
                        plane.rowStride / plane.pixelStride, it.height, Bitmap.Config.ARGB_8888
                    )
                    padded.copyPixelsFromBuffer(plane.buffer)
                    Bitmap.createBitmap(padded, 0, 0, it.width, it.height)
                        .also { cropped -> if (cropped !== padded) padded.recycle() }
                }
                finishCapture()
                scan(bitmap)
            }, handler)
            virtual.resize(size.x, size.y, resources.displayMetrics.densityDpi)
            virtual.surface = images.surface
        }, 200)
    }

    private fun finishCapture() {
        handler.removeCallbacks(timeout)
        display?.surface = null
        reader?.setOnImageAvailableListener(null, null)
        reader?.close()
        reader = null
        bubble?.visibility = View.VISIBLE
        busy = false
    }

    private fun scan(bitmap: Bitmap) {
        job = scope.launch {
            try {
                val blocks = manager.recognize(bitmap).mapNotNull { b -> b.boundingBox?.let { b.text to it } }
                if (blocks.isEmpty()) toast("No text found (protected screens appear blank)")
                else selection = TextSelectionOverlay(this@ScreenCaptureService, blocks) { text ->
                    clearResults()
                    text?.let(::showPopup)
                }.also { windows.addView(it, fullScreenParams()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast("Text recognition failed: ${e.message}")
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun showPopup(text: String) {
        val themed = ContextThemeWrapper(this, com.example.screentranslator.R.style.Theme_Translator)
        val view = PopupBinding.inflate(LayoutInflater.from(themed))
        view.original.text = text
        view.close.setOnClickListener { clearResults() }
        view.copyOriginal.setOnClickListener { copy(text) }
        view.copyTranslation.setOnClickListener { copy(view.translated.text.toString()) }
        fun translate() {
            job?.cancel()
            view.progress.visibility = View.VISIBLE
            view.retry.visibility = View.GONE
            view.copyTranslation.isEnabled = false
            view.translated.text = ""
            job = scope.launch {
                try {
                    view.translated.text = manager.translate(text)
                    view.copyTranslation.isEnabled = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    view.translated.text = "Translation failed. Check internet for the first model download."
                    view.retry.visibility = View.VISIBLE
                }
                view.progress.visibility = View.GONE
            }
        }
        view.retry.setOnClickListener { translate() }
        popup = view.root
        windows.addView(view.root, overlayParams(-1, -2).apply { gravity = Gravity.BOTTOM })
        translate()
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("text", text))
    }

    private fun clearResults() {
        job?.cancel()
        selection?.let(windows::removeView)
        popup?.let(windows::removeView)
        selection = null
        popup = null
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (running) clearResults() // Old boxes no longer match after rotation.
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        if (::windows.isInitialized) {
            clearResults()
            bubble?.let(windows::removeView)
        }
        scope.cancel()
        display?.release()
        reader?.close()
        projection?.stop()
        manager.close()
        super.onDestroy()
    }
}
