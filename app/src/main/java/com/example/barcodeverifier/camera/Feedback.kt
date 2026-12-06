package com.example.barcodeverifier.camera

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.barcodeverifier.data.Settings

/** Haptic + sound feedback, rate-limited so 20 new codes do not buzz 20 times. */
class Feedback(context: Context, private val settings: Settings) {
    @Suppress("DEPRECATION")
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31)
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    private val tone: ToneGenerator? =
        try { ToneGenerator(AudioManager.STREAM_MUSIC, 60) } catch (e: RuntimeException) { null }

    private var last = 0L

    private fun allowed(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - last < 200) return false
        last = now
        return true
    }

    fun good() {
        if (!allowed()) return
        val s = settings.state.value
        if (s.haptics) vibrator?.vibrate(VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE))
        if (s.sound) tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 80)
    }

    fun bad() {
        if (!allowed()) return
        val s = settings.state.value
        if (s.haptics) vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 60, 50, 60), -1))
        if (s.sound) tone?.startTone(ToneGenerator.TONE_PROP_NACK, 200)
    }

    fun release() {
        tone?.release()
    }
}
