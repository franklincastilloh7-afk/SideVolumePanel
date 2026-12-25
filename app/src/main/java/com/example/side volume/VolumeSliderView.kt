package com.example.sidevolume

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View

fun Context.dp(value: Int): Int =
    (value * resources.displayMetrics.density).toInt()

fun Context.dpf(value: Float): Float =
    value * resources.displayMetrics.density

/**
 * Control vertical de volumen. Conserva el valor táctil mientras se arrastra
 * y notifica al controlador para escribir el volumen del stream asignado.
 */
class VolumeSliderView(context: Context) : View(context) {

    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var icon: Drawable? = null
        set(value) {
            field = value
            invalidate()
        }

    var trackColor: Int = 0xFFD8D1E2.toInt()
    var fillColor: Int = 0xFF52658F.toInt()
    var handleColor: Int = 0xFF52658F.toInt()
    var iconColor: Int = 0xFF252333.toInt()
    var iconOnFillColor: Int = 0xFFF0EAF6.toInt()

    var handleExtra: Float = 0f
    var onUserChange: ((Float) -> Unit)? = null
    var onTouching: ((Boolean) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackRect = RectF()
    private val drawRect = RectF()
    private val clipPath = Path()
    private var activePointerId = MotionEvent.INVALID_POINTER_ID

    init {
        isClickable = true
        isFocusable = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val radius = w * 0.36f
        val handleHeight = context.dpf(5f)
        val gap = context.dpf(6f)
        val corner = context.dpf(8f)

        trackRect.set(0f, 0f, w, h)
        paint.color = trackColor
        canvas.drawRoundRect(trackRect, radius, radius, paint)

        val handleTop = (h - handleHeight) * (1f - progress)
        val fillTop = handleTop + handleHeight + gap

        canvas.save()
        clipPath.reset()
        clipPath.addRoundRect(trackRect, radius, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)
        if (fillTop < h) {
            paint.color = fillColor
            drawRect.set(0f, fillTop, w, h + corner)
            canvas.drawRoundRect(drawRect, corner, corner, paint)
        }
        canvas.restore()

        paint.color = handleColor
        drawRect.set(
            -handleExtra,
            handleTop,
            w + handleExtra,
            handleTop + handleHeight
        )
        canvas.drawRoundRect(
            drawRect,
            handleHeight / 2f,
            handleHeight / 2f,
            paint
        )

        icon?.let { drawable ->
            val size = context.dp(22)
            val top = context.dp(13)
            val left = (width - size) / 2
            drawable.setBounds(left, top, left + size, top + size)
            drawable.setTint(
                if (fillTop < top + size) iconOnFillColor else iconColor
            )
            drawable.draw(canvas)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                parent?.requestDisallowInterceptTouchEvent(true)
                onTouching?.invoke(true)
                updateFromY(event.y)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(activePointerId)
                if (index >= 0) updateFromY(event.getY(index))
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                if (event.getPointerId(index) == activePointerId) {
                    val replacement = if (index == 0) 1 else 0
                    if (replacement < event.pointerCount) {
                        activePointerId = event.getPointerId(replacement)
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                performClick()
                activePointerId = MotionEvent.INVALID_POINTER_ID
                onTouching?.invoke(false)
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                activePointerId = MotionEvent.INVALID_POINTER_ID
                onTouching?.invoke(false)
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun updateFromY(y: Float) {
        if (height <= 0) return
        progress = 1f - (y / height).coerceIn(0f, 1f)
        onUserChange?.invoke(progress)
    }
}
