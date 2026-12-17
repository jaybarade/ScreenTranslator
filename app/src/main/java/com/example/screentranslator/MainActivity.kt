package com.example.screentranslator

import android.Manifest
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.screentranslator.databinding.ActivityMainBinding
import com.example.screentranslator.service.ScreenCaptureService
import com.example.screentranslator.translator.TranslationManager
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val manager = TranslationManager()
    private var model = "Hindi model: tap download to check"

    private val notifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val consent =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == RESULT_OK && data != null) {
                ContextCompat.startForegroundService(
                    this, Intent(this, ScreenCaptureService::class.java)
                        .putExtra(ScreenCaptureService.CODE, result.resultCode)
                        .putExtra(ScreenCaptureService.DATA, data)
                )
                moveTaskToBack(true)
            } else refresh("Screen capture permission denied")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)

        binding.overlayButton.setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
        binding.modelButton.setOnClickListener {
            model = "Hindi model: downloading…"
            refresh()
            lifecycleScope.launch {
                model = try {
                    manager.downloadModel()
                    "Hindi model: ready (works offline)"
                } catch (e: Exception) {
                    "Hindi model: download failed. Check your internet."
                }
                refresh()
            }
        }
        binding.toggleButton.setOnClickListener {
            when {
                ScreenCaptureService.running -> {
                    stopService(Intent(this, ScreenCaptureService::class.java))
                    binding.root.postDelayed({ refresh() }, 300)
                }
                !Settings.canDrawOverlays(this) -> refresh("Missing: display over other apps")
                else -> {
                    val media = getSystemService(MediaProjectionManager::class.java)
                    consent.launch(
                        if (Build.VERSION.SDK_INT >= 34) media.createScreenCaptureIntent(
                            MediaProjectionConfig.createConfigForDefaultDisplay()
                        ) else media.createScreenCaptureIntent()
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh(error: String? = null) {
        val overlay = if (Settings.canDrawOverlays(this)) "allowed" else "missing"
        val capture = if (ScreenCaptureService.running) "active" else "asked when you start"
        binding.status.text = listOfNotNull(
            "Overlay permission: $overlay", "Screen capture: $capture", model, error
        ).joinToString("\n")
        binding.toggleButton.setText(if (ScreenCaptureService.running) R.string.stop else R.string.start)
    }

    override fun onDestroy() {
        manager.close()
        super.onDestroy()
    }
}
