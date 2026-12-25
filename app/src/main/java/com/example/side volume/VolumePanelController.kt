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
 * Panel lateral de volumen.
 * La misma paleta y proporciones se utilizan en los modos compacto y expandido.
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

    /*
     * STREAM_RING suele ser el stream que gobierna tono y notificaciones en muchos
     * teléfonos Android. Mostrar STREAM_NOTIFICATION además de STREAM_RING crea
     * dos controles duplicados en esos dispositivos. Se muestra un único control
     * combinado para evitar esa duplicación.
     */
    private val expandedStreams = listOf(
        AudioManager.STREAM_MUSIC,
        AudioManager.STREAM_VOICE_CALL,
        AudioManager.STREAM_RING,
        AudioManager.STREAM_ALARM
    )

    fun onVolumeKey(direction: Int) {
        val stream = pickStream()
        try {
            audio.adjustStreamVolume(stream, direction, 0)
        } catch (_: SecurityException) {
        }
        show(stream)
    }

    fun onSystemVolumeChanged() {
        if (root != null && !hiding && !dragging) refresh()
    }

    fun destroy() {
        handler.removeCallbacks(hideRunnable)
        removeRoot()
    }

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
        val current = root ?: return
        if (hiding) return
        hiding = true
        expanded = false
        current.animate().alpha(0f).setDuration(170).withEndAction {
            if (root === current && hiding) removeRoot()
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

    private fun windowParams(width: Int, height: Int, gravity: Int) =
        WindowManager.LayoutParams(
            width,
            height,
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
            container.translationX = if (expanded) 0f else dp(22).toFloat()
            container.animate().alpha(1f).translationX(0f).setDuration(180).start()
        }
        refresh()
    }

    private fun buildCollapsed(): View {
        val column = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = rounded(PANEL_SURFACE, 30)
        }

        ringerButton = iconView(ringerIcon(), ICON_ON_SURFACE, SURFACE_VARIANT, 22) {
            cycleRinger()
        }
        column.addView(ringerButton, LinearLayout.LayoutParams(dp(44), dp(44)))

        val slider = createSlider(collapsedStream)
        sliders[collapsedStream] = slider
        column.addView(
            slider,
            LinearLayout.LayoutParams(dp(48), dp(210)).apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
        )

        column.addView(
            iconView(R.drawable.ic_captions_off, ICON_ON_SURFACE, SURFACE_VARIANT, 22) {
                openSettings(Settings.ACTION_CAPTIONING_SETTINGS)
            },
            LinearLayout.LayoutParams(dp(44), dp(44))
        )
        column.addView(
            iconView(R.drawable.ic_tune, ICON_ON_SURFACE, SURFACE_VARIANT, 22) {
                expanded = true
                render(animate = true)
                scheduleHide()
            },
            LinearLayout.LayoutParams(dp(44), dp(44)).apply { topMargin = dp(5) }
        )
        return column
    }

    private fun buildExpanded(): View {
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = rounded(PANEL_SURFACE, 28)
            isClickable = true
        }

        btDeviceName()?.let { name ->
            card.addView(
                TextView(service).apply {
                    text = name
                    setTextColor(ICON_ON_SURFACE)
                    textSize = 13f
                    setPadding(dp(12), dp(7), dp(12), dp(7))
                    background = rounded(SURFACE_VARIANT, 18)
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.END
                    bottomMargin = dp(10)
                }
            )
        }

        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        expandedStreams.forEach { stream ->
            val slider = createSlider(stream)
            sliders[stream] = slider
            row.addView(
                slider,
                LinearLayout.LayoutParams(0, dp(210), 1f).apply {
                    setMargins(dp(4), 0, dp(4), 0)
                }
            )
        }
        card.addView(
            row,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val actions = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun actionParams(width: Int, weight: Float = 0f) =
            LinearLayout.LayoutParams(width, dp(44), weight).apply {
                setMargins(dp(3), 0, dp(3), 0)
            }

        actions.addView(
            iconView(R.drawable.ic_settings, ICON_ON_SURFACE, SURFACE_VARIANT, 22) {
                openSettings(Settings.ACTION_SOUND_SETTINGS)
            },
            actionParams(dp(44))
        )

        micButton = iconView(R.drawable.ic_mic, ICON_ON_SURFACE, SURFACE_VARIANT, 22) {
            try {
                audio.isMicrophoneMute = !audio.isMicrophoneMute
            } catch (_: SecurityException) {
            }
            refresh()
        }
        actions.addView(micButton, actionParams(0, 1f))

        actions.addView(
            iconView(R.drawable.ic_captions_off, ICON_ON_SURFACE, SURFACE_VARIANT, 22) {
                openSettings(Settings.ACTION_CAPTIONING_SETTINGS)
            },
            actionParams(0, 1f)
        )
        actions.addView(
            iconView(R.drawable.ic_check, ICON_ON_SURFACE, SURFACE_VARIANT, 22) {
                hide()
            },
            actionParams(dp(44))
        )
        card.addView(
            actions,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        )
        return card
    }

    private fun refresh() {
        if (dragging) return
        sliders.forEach { (stream, slider) ->
            slider.progress = toProgress(stream)
            slider.icon = ContextCompat.getDrawable(service, iconFor(stream))?.mutate()
        }
        ringerButton?.setImageDrawable(
            ContextCompat.getDrawable(service, ringerIcon())
        )
        micButton?.let {
            val muted = audio.isMicrophoneMute
            it.setImageDrawable(
                ContextCompat.getDrawable(
                    service,
                    if (muted) R.drawable.ic_mic_off else R.drawable.ic_mic
                )
            )
            it.setColorFilter(ICON_ON_SURFACE)
            it.background = rounded(
                if (muted) ACCENT_CONTAINER else SURFACE_VARIANT,
                22
            )
        }
    }

    private fun minVolume(stream: Int): Int = when {
        Build.VERSION.SDK_INT >= 28 -> audio.getStreamMinVolume(stream)
        stream == AudioManager.STREAM_VOICE_CALL -> 1
        else -> 0
    }

    private fun toProgress(stream: Int): Float {
        val min = minVolume(stream)
        val max = audio.getStreamMaxVolume(stream)
        if (max <= min) return 0f
        return ((audio.getStreamVolume(stream) - min).toFloat() / (max - min))
            .coerceIn(0f, 1f)
    }

    /**
     * Escribe el valor real del stream correspondiente. En particular, el slider
     * multimedia usa STREAM_MUSIC y no el stream de tono. Se vuelve a leer el valor
     * al terminar el gesto para reflejar cualquier límite aplicado por Android/OEM.
     */
    private fun setProgress(stream: Int, progress: Float) {
        val min = minVolume(stream)
        val max = audio.getStreamMaxVolume(stream)
        if (max <= min) return
        val target = (min + progress.coerceIn(0f, 1f) * (max - min)).roundToInt()
        try {
            audio.setStreamVolume(stream, target.coerceIn(min, max), 0)
        } catch (_: SecurityException) {
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun cycleRinger() {
        val notificationManager = service.getSystemService(NotificationManager::class.java)
        val canSetSilent = notificationManager.isNotificationPolicyAccessGranted
        try {
            audio.ringerMode = when (audio.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                AudioManager.RINGER_MODE_VIBRATE ->
                    if (canSetSilent) AudioManager.RINGER_MODE_SILENT
                    else AudioManager.RINGER_MODE_NORMAL
                else -> AudioManager.RINGER_MODE_NORMAL
            }
        } catch (_: SecurityException) {
        }
        refresh()
    }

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
        AudioManager.STREAM_ALARM -> R.drawable.ic_alarm
        else -> R.drawable.ic_music_note
    }

    private fun btDeviceName(): String? =
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            }?.productName?.toString()

    private fun openSettings(action: String) {
        try {
            service.startActivity(
                Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
        hide()
    }

    private fun createSlider(stream: Int) = VolumeSliderView(service).apply {
        trackColor = SURFACE_VARIANT
        fillColor = ACCENT
        handleColor = ACCENT
        iconColor = ICON_ON_SURFACE
        iconOnFillColor = PANEL_SURFACE
        onUserChange = { value ->
            setProgress(stream, value)
            scheduleHide()
        }
        onTouching = { touching ->
            dragging = touching
            if (touching) {
                handler.removeCallbacks(hideRunnable)
            } else {
                // Lee el volumen final del sistema una vez soltado el control.
                refresh()
                scheduleHide()
            }
        }
    }

    private fun iconView(
        @DrawableRes resource: Int,
        tint: Int,
        backgroundColor: Int?,
        radiusDp: Int,
        onClick: () -> Unit
    ) = ImageView(service).apply {
        setImageDrawable(ContextCompat.getDrawable(service, resource))
        setColorFilter(tint)
        scaleType = ImageView.ScaleType.CENTER
        if (backgroundColor != null) {
            background = rounded(backgroundColor, radiusDp)
        }
        contentDescription = "Control de volumen"
        setOnClickListener {
            onClick()
            if (root != null) scheduleHide()
        }
    }

    private fun rounded(color: Int, radiusDp: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = service.dpf(radiusDp.toFloat())
        }

    private fun dp(value: Int) = service.dp(value)

    private companion object {
        // Paleta compartida por el panel compacto y el expandido.
        const val PANEL_SURFACE = 0xFFF0EAF6.toInt()
        const val SURFACE_VARIANT = 0xFFD8D1E2.toInt()
        const val ICON_ON_SURFACE = 0xFF252333.toInt()
        const val ACCENT = 0xFF52658F.toInt()
        const val ACCENT_CONTAINER = 0xFFC5D4F5.toInt()
    }
}
