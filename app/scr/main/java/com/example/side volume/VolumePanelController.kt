package com.example.sidevolume

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

/**
 * Dibuja el panel de volumen como overlay de accesibilidad.
 *  - Modo compacto: píldora lateral derecha con timbre + slider + subtítulos + botón de ajustes.
 *  - Modo expandido: tarjeta central con los 5 sliders (multimedia, llamada, tono, notificaciones, alarma).
 */
class VolumePanelController(private val service: AccessibilityService) {

    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val audio = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())

    private var root: FrameLayout? = null
    private var expanded = false
    private var hiding = false
    private var dragging = false
    private var collapsedStream = AudioManager.STREAM_RING

    private val sliders = LinkedHashMap<Int, VolumeSliderView>()
    private var ringerButton: ImageView? = null
    private var micButton: ImageView? = null

    private val hideRunnable = Runnable { hide() }

    private val expandedStreams = listOf(
        AudioManager.STREAM_MUSIC,
        AudioManager.STREAM_VOICE_CALL,
        AudioManager.STREAM_RING,
        AudioManager.STREAM_NOTIFICATION,
        AudioManager.STREAM_ALARM
    )

    // ---------------------------------------------------------------- API pública

    fun onVolumeKey(direction: Int) {
        val stream = pickStream()
        try {
            audio.adjustStreamVolume(stream, direction, 0) // flags = 0 → sin panel del sistema
        } catch (_: SecurityException) {
        }
        show(stream)
    }

    fun onSystemVolumeChanged() {
        if (root != null && !hiding) refresh()
    }

    fun destroy() {
        handler.removeCallbacks(hideRunnable)
        removeRoot()
    }

    // ---------------------------------------------------------------- mostrar / ocultar

    private fun pickStream(): Int = when {
        audio.mode == AudioManager.MODE_IN_CALL ||
            audio.mode == AudioManager.MODE_IN_COMMUNICATION -> AudioManager.STREAM_VOICE_CALL
        audio.isMusicActive -> AudioManager.STREAM_MUSIC
        else -> AudioManager.STREAM_RING
    }

    private fun show(stream: Int) {
        if (hiding) removeRoot()
        if (root == null) {
            collapsedStream = stream
            render(animate = true)
        } else if (!expanded && stream != collapsedStream) {
            collapsedStream = stream
            render(animate = false)
        } else {
            refresh()
        }
        scheduleHide()
    }

    private fun scheduleHide() {
        handler.removeCallbacks(hideRunnable)
        handler.postDelayed(hideRunnable, if (expanded) 6000L else 2500L)
    }

    fun hide() {
        handler.removeCallbacks(hideRunnable)
        val r = root ?: return
        if (hiding) return
        hiding = true
        expanded = false
        r.animate().alpha(0f).setDuration(160).withEndAction {
            if (root === r && hiding) removeRoot()
        }.start()
    }

    private fun removeRoot() {
        root?.let {
            it.animate().cancel()
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        root = null
        hiding = false
        dragging = false
        sliders.clear()
        ringerButton = null
        micButton = null
    }

    // ---------------------------------------------------------------- render

    private fun windowParams(w: Int, h: Int, gravity: Int) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).also { it.gravity = gravity }

    private fun render(animate: Boolean) {
        removeRoot()
        val container = FrameLayout(service)
        val params: WindowManager.LayoutParams

        if (expanded) {
            params = windowParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
            container.setBackgroundColor(0x66000000)
            container.setOnClickListener { hide() }
            container.addView(
                buildExpanded(),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                ).apply { setMargins(dp(16), 0, dp(16), 0) }
            )
        } else {
            params = windowParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.CENTER_VERTICAL
            ).also { it.x = dp(8) }
            container.addView(buildCollapsed())
        }

        wm.addView(container, params)
        root = container

        if (animate) {
            container.alpha = 0f
            container.translationX = if (expanded) 0f else dp(24).toFloat()
            container.animate().alpha(1f).translationX(0f).setDuration(160).start()
        }
        refresh()
    }

    // ---------------------------------------------------------------- compacto

    private fun buildCollapsed(): View {
        val col = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rounded(0xD94A6078.toInt(), 36)
        }

        ringerButton = iconView(ringerIcon(), BLUE_TRACK, BLUE_FILL, 24) { cycleRinger() }
        col.addView(ringerButton, LinearLayout.LayoutParams(dp(48), dp(48)))

        val slider = createSlider(
            collapsedStream, BLUE_TRACK, BLUE_FILL, BLUE_ICON, BLUE_TRACK, 0
        )
        sliders[collapsedStream] = slider
        col.addView(slider, LinearLayout.LayoutParams(dp(52), dp(230)).apply {
            topMargin = dp(10); bottomMargin = dp(10)
        })

        col.addView(
            iconView(R.drawable.ic_captions_off, BLUE_ICON, BLUE_TRACK, 16) {
                openSettings(Settings.ACTION_CAPTIONING_SETTINGS)
            },
            LinearLayout.LayoutParams(dp(48), dp(48))
        )
        col.addView(
            iconView(R.drawable.ic_tune, BLUE_FILL, null, 0) {
                expanded = true
                render(animate = false)
                scheduleHide()
            },
            LinearLayout.LayoutParams(dp(48), dp(48)).apply { topMargin = dp(6) }
        )
        return col
    }

    // ---------------------------------------------------------------- expandido

    private fun buildExpanded(): View {
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(0xF0303134.toInt(), 32)
            isClickable = true
        }

        btDeviceName()?.let { name ->
            card.addView(
                TextView(service).apply {
                    text = name
                    setTextColor(DARK_LIGHT)
                    textSize = 14f
                    setPadding(dp(14), dp(8), dp(14), dp(8))
                    background = rounded(0x33FFFFFF, 20)
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { gravity = Gravity.END; bottomMargin = dp(12) }
            )
        }

        val row = LinearLayout(service).apply { orientation = LinearLayout.HORIZONTAL }
        for (s in expandedStreams) {
            val sl = createSlider(s, DARK_TRACK, DARK_LIGHT, DARK_LIGHT, DARK_TRACK, 4)
            sliders[s] = sl
            row.addView(sl, LinearLayout.LayoutParams(0, dp(260), 1f).apply {
                setMargins(dp(6), 0, dp(6), 0)
            })
        }
        card.addView(
            row,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val bottom = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun lp(w: Int, weight: Float = 0f) =
            LinearLayout.LayoutParams(w, dp(48), weight).apply { setMargins(dp(4), 0, dp(4), 0) }

        bottom.addView(
            iconView(R.drawable.ic_settings, DARK_LIGHT, null, 0) {
                openSettings(Settings.ACTION_SOUND_SETTINGS)
            }, lp(dp(48))
        )
        micButton = iconView(R.drawable.ic_mic, DARK_TRACK, DARK_LIGHT, 24) {
            audio.isMicrophoneMute = !audio.isMicrophoneMute
            refresh()
        }
        bottom.addView(micButton, lp(0, 1f))
        bottom.addView(
            iconView(R.drawable.ic_captions_off, DARK_LIGHT, DARK_TRACK, 24) {
                openSettings(Settings.ACTION_CAPTIONING_SETTINGS)
            }, lp(0, 1f)
        )
        bottom.addView(
            iconView(R.drawable.ic_check, DARK_LIGHT, null, 0) { hide() }, lp(dp(48))
        )
        card.addView(
            bottom,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        )
        return card
    }

    // ---------------------------------------------------------------- refresco de estado

    private fun refresh() {
        if (dragging) return
        for ((stream, slider) in sliders) {
            slider.progress = toProgress(stream)
            slider.icon = ContextCompat.getDrawable(service, iconFor(stream))?.mutate()
        }
        ringerButton?.setImageDrawable(ContextCompat.getDrawable(service, ringerIcon()))
        micButton?.let { m ->
            val muted = audio.isMicrophoneMute
            m.setImageDrawable(
                ContextCompat.getDrawable(service, if (muted) R.drawable.ic_mic_off else R.drawable.ic_mic)
            )
            m.setColorFilter(if (muted) DARK_LIGHT else DARK_TRACK)
            m.background = rounded(if (muted) DARK_TRACK else DARK_LIGHT, 24)
        }
    }

    // ---------------------------------------------------------------- volumen

    private fun minVol(stream: Int): Int = when {
        Build.VERSION.SDK_INT >= 28 -> audio.getStreamMinVolume(stream)
        stream == AudioManager.STREAM_VOICE_CALL -> 1
        else -> 0
    }

    private fun toProgress(stream: Int): Float {
        val min = minVol(stream)
        val max = audio.getStreamMaxVolume(stream)
        if (max <= min) return 0f
        return (audio.getStreamVolume(stream) - min).toFloat() / (max - min)
    }

    private fun setProgress(stream: Int, p: Float) {
        val min = minVol(stream)
        val max = audio.getStreamMaxVolume(stream)
        val v = (min + p * (max - min)).roundToInt()
        try {
            audio.setStreamVolume(stream, v, 0)
        } catch (_: SecurityException) {
            // Algunos streams (tono/notificaciones) pueden requerir acceso a "No molestar".
        }
    }

    private fun cycleRinger() {
        val nm = service.getSystemService(NotificationManager::class.java)
        val canSilent = nm.isNotificationPolicyAccessGranted
        try {
            audio.ringerMode = when (audio.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                AudioManager.RINGER_MODE_VIBRATE ->
                    if (canSilent) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL
                else -> AudioManager.RINGER_MODE_NORMAL
            }
        } catch (_: SecurityException) {
        }
        refresh()
    }

    // ---------------------------------------------------------------- helpers

    @DrawableRes
    private fun ringerIcon(): Int = when (audio.ringerMode) {
        AudioManager.RINGER_MODE_SILENT -> R.drawable.ic_notifications_off
        AudioManager.RINGER_MODE_VIBRATE -> R.drawable.ic_vibration
        else -> R.drawable.ic_notifications
    }

    @DrawableRes
    private fun iconFor(stream: Int): Int = when (stream) {
        AudioManager.STREAM_MUSIC -> R.drawable.ic_music_note
        AudioManager.STREAM_VOICE_CALL -> R.drawable.ic_call
        AudioManager.STREAM_RING -> ringerIcon()
        AudioManager.STREAM_NOTIFICATION -> R.drawable.ic_notifications
        else -> R.drawable.ic_alarm
    }

    private fun btDeviceName(): String? = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }?.productName?.toString()

    private fun openSettings(action: String) {
        try {
            service.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
        hide()
    }

    private fun createSlider(
        stream: Int, track: Int, fill: Int, icon: Int, onFill: Int, extraDp: Int
    ) = VolumeSliderView(service).apply {
        trackColor = track
        fillColor = fill
        handleColor = fill
        iconColor = icon
        iconOnFillColor = onFill
        handleExtra = service.dpf(extraDp.toFloat())
        onUserChange = { p ->
            setProgress(stream, p)
            scheduleHide()
        }
        onTouching = { touching ->
            dragging = touching
            if (touching) handler.removeCallbacks(hideRunnable) else {
                scheduleHide()
                refresh()
            }
        }
    }

    private fun iconView(
        @DrawableRes res: Int, tint: Int, bg: Int?, radiusDp: Int, onClick: () -> Unit
    ) = ImageView(service).apply {
        setImageDrawable(ContextCompat.getDrawable(service, res))
        setColorFilter(tint)
        scaleType = ImageView.ScaleType.CENTER
        if (bg != null) background = rounded(bg, radiusDp)
        setOnClickListener {
            onClick()
            if (root != null) scheduleHide()
        }
    }

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = service.dpf(radiusDp.toFloat())
    }

    private fun dp(v: Int) = service.dp(v)

    private companion object {
        // Paleta compacta (azul)
        const val BLUE_TRACK = 0xFF0A2150.toInt()
        const val BLUE_FILL = 0xFF80B4FF.toInt()
        const val BLUE_ICON = 0xFFDCE8FF.toInt()

        // Paleta expandida (oscura)
        const val DARK_TRACK = 0xFF1B1B1D.toInt()
        const val DARK_LIGHT = 0xFFE6E1EC.toInt()
    }
}
