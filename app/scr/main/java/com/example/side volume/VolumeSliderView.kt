package com.example.sidevolume

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
fun Context.dpf(value: Float): Float = value * resources.displayMetrics.density

/**
 * Slider vertical dibujado a mano: pista redondeada, relleno desde abajo,
 * una "barra" (handle) separada del relleno y un icono arriba.
 */
class VolumeSliderView(context: Context) : View(context) {

    /** 0f..1f */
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

    var trackColor: Int = 0xFF0A2150.toInt()
    var fillColor: Int = 0xFF80B4FF.toInt()
    var handleColor: Int = 0xFF80B4FF.toInt()
    var iconColor: Int = 0xFFDCE8FF.toInt()
    var iconOnFillColor: Int = 0xFF0A2150.toInt()

    /** Cuánto sobresale la barra por cada lado de la pista (px). */
    var handleExtra: Float = 0f

    var onUserChange: ((Float) -> Unit)? = null
    var onTouching: ((Boolean) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackRect = RectF()
    private val rect = RectF()
    private val clip = Path()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val radius = w * 0.36f
        val handleH = context.dpf(5f)
        val gap = context.dpf(6f)
        val smallR = context.dpf(8f)

        trackRect.set(0f, 0f, w, h)
        paint.color = trackColor
        canvas.drawRoundRect(trackRect, radius, radius, paint)

        val handleTop = (h - handleH) * (1f - progress)
        val fillTop = handleTop + handleH + gap

        // Relleno recortado a la forma de la pista
        canvas.save()
        clip.reset()
        clip.addRoundRect(trackRect, radius, radius, Path.Direction.CW)
        canvas.clipPath(clip)
        if (fillTop < h) {
            paint.color = fillColor
            rect.set(0f, fillTop, w, h + smallR)
            canvas.drawRoundRect(rect, smallR, smallR, paint)
        }
        canvas.restore()

        // Barra / handle
        paint.color = handleColor
        rect.set(-handleExtra, handleTop, w + handleExtra, handleTop + handleH)
        canvas.drawRoundRect(rect, handleH / 2, handleH / 2, paint)

        // Icono arriba
        icon?.let { d ->
            val size = context.dp(24)
            val top = context.dp(16)
            val left = (width - size) / 2
            d.setBounds(left, top, left + size, top + size)
            val overFill = fillTop < top + size
            d.setTint(if (overFill) iconOnFillColor else iconColor)
            d.draw(canvas)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                onTouching?.invoke(true)
                update(e.y)
            }
            MotionEvent.ACTION_MOVE -> update(e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onTouching?.invoke(false)
        }
        return true
    }

    private fun update(y: Float) {
        if (height == 0) return
        progress = 1f - (y / height).coerceIn(0f, 1f)
        onUserChange?.invoke(progress)
    }
}
