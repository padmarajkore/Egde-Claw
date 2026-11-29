package ai.androidclaw.runtime.control

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * The floating bubble button that stays on screen.
 * Tap: toggle chat panel. Drag: move around the screen.
 */
class FloatingBubbleView(context: Context) : View(context) {

    var onTap: (() -> Unit)? = null
    var onDrag: ((Float, Float) -> Unit)? = null

    private val bubbleSize = (56 * resources.displayMetrics.density).toInt()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 22 * resources.displayMetrics.density
        textAlign = Paint.Align.CENTER
    }
    private val statusTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 14 * resources.displayMetrics.density
        textAlign = Paint.Align.LEFT
    }

    var statusText: String? = null
        set(value) {
            field = value
            requestLayout()
            invalidate()
        }

    private var lastX = 0f
    private var lastY = 0f
    private var isDragging = false
    private var touchSlop = 8f * resources.displayMetrics.density

    private val gradient = android.graphics.RadialGradient(
        bubbleSize / 2f, bubbleSize / 2f, bubbleSize / 2f,
        intArrayOf(Color.parseColor("#7C3AED"), Color.parseColor("#4C1D95")),
        null,
        android.graphics.Shader.TileMode.CLAMP,
    )

    init {
        paint.shader = gradient
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val textWidth = statusText?.let { statusTextPaint.measureText(it) } ?: 0f
        val w = if (textWidth > 0) (bubbleSize + textWidth + 32 * resources.displayMetrics.density).toInt() else bubbleSize
        setMeasuredDimension(w, bubbleSize)
    }

    override fun onDraw(canvas: Canvas) {
        val r = (bubbleSize / 2f) - 4f
        val text = statusText
        
        if (text != null) {
            // Pill background
            paint.shader = null
            paint.color = Color.parseColor("#99000000") // Transparent black
            val rect = RectF(4f, 4f, width - 4f, bubbleSize - 4f)
            canvas.drawRoundRect(rect, r, r, paint)
            
            // Icon
            canvas.drawText("🤖", bubbleSize / 2f, bubbleSize / 2f + textPaint.textSize / 3f, textPaint)
            
            // Text
            canvas.drawText(text, bubbleSize.toFloat(), bubbleSize / 2f + statusTextPaint.textSize / 3f, statusTextPaint)
        } else {
            val cx = width / 2f
            val cy = height / 2f

            // Shadow
            paint.shader = null
            paint.color = Color.parseColor("#33000000")
            canvas.drawCircle(cx + 3f, cy + 3f, r, paint)

            // Bubble gradient
            paint.shader = gradient
            canvas.drawCircle(cx, cy, r, paint)

            // Icon text: robot emoji
            canvas.drawText("🤖", cx, cy + textPaint.textSize / 3f, textPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (statusText != null) return false
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.rawX
                lastY = event.rawY
                isDragging = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - lastX
                val dy = event.rawY - lastY
                if (!isDragging && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                    isDragging = true
                }
                if (isDragging) {
                    onDrag?.invoke(dx, dy)
                    lastX = event.rawX
                    lastY = event.rawY
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!isDragging) {
                    onTap?.invoke()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
