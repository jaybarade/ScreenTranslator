package com.example.screentranslator.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.os.Build
import android.view.*
import android.widget.TextView
import kotlin.math.abs

fun overlayParams(width: Int, height: Int) = WindowManager.LayoutParams(
    width, height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
).apply { gravity = Gravity.TOP or Gravity.START }

fun fullScreenParams() = overlayParams(-1, -1).apply {
    flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode =
        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
}

/** Outlines OCR blocks. A tap picks a block; a tap elsewhere dismisses. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class TextSelectionOverlay(
    context: Context,
    private val blocks: List<Pair<String, Rect>>,
    private val onPick: (String?) -> Unit
) : View(context) {
    private val paint = Paint().apply {
        color = Color.rgb(103, 80, 164); style = Paint.Style.STROKE; strokeWidth = 5f
    }
    private val origin = IntArray(2)

    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(origin)
        canvas.drawColor(0x33000000)
        canvas.translate(-origin[0].toFloat(), -origin[1].toFloat())
        blocks.forEach { canvas.drawRect(it.second, paint) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            val x = event.rawX.toInt()
            val y = event.rawY.toInt()
            onPick(blocks.firstOrNull { it.second.contains(x, y) }?.first)
        }
        return true
    }
}

/** Draggable bubble with edge snapping and saved position. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility", "SetTextI18n")
class FloatingBubbleView(
    context: Context,
    private val windows: WindowManager,
    onTap: () -> Unit,
    onStop: () -> Unit
) : TextView(context) {
    private val prefs = context.getSharedPreferences("bubble", Context.MODE_PRIVATE)
    private val size = (56 * resources.displayMetrics.density).toInt()
    val params = overlayParams(size, size).apply {
        x = prefs.getInt("x", 0); y = prefs.getInt("y", 300)
    }

    init {
        text = "अ"; textSize = 24f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(Color.rgb(103, 80, 164))
        }
        var startX = 0f; var startY = 0f; var fromX = 0; var fromY = 0
        var moved = false
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = e.rawX; startY = e.rawY; fromX = params.x; fromY = params.y; moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - startX
                    val dy = e.rawY - startY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        params.x = fromX + dx.toInt(); params.y = fromY + dy.toInt()
                        windows.updateViewLayout(this, params)
                    }
                }
                MotionEvent.ACTION_UP -> when {
                    moved -> {
                        val screen = resources.displayMetrics.widthPixels
                        params.x = if (params.x + size / 2 < screen / 2) 0 else screen - size
                        windows.updateViewLayout(this, params)
                        prefs.edit().putInt("x", params.x).putInt("y", params.y).apply()
                    }
                    e.eventTime - e.downTime > ViewConfiguration.getLongPressTimeout() -> onStop()
                    else -> onTap()
                }
            }
            true
        }
    }
}
