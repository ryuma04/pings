package com.pings.app.sos

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Multi-modal SOS alert feedback adapted from Ping's SosManager:
 * plays Morse-code SOS vibration (... --- ...) and an optional alarm sound.
 */
class SosAlarmController(private val context: Context) {

    private var activeRingtone: Ringtone? = null

    fun triggerAlert(playSound: Boolean = false) {
        vibrateSosPattern()
        if (playSound) playAlarmTone()
    }

    fun stopAlert() {
        try {
            activeRingtone?.stop()
        } catch (_: Exception) { }
        activeRingtone = null
        try {
            getVibrator()?.cancel()
        } catch (_: Exception) { }
    }

    private fun vibrateSosPattern() {
        try {
            val vibrator = getVibrator() ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(MORSE_SOS_PATTERN, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(MORSE_SOS_PATTERN, -1)
            }
        } catch (_: Exception) { }
    }

    private fun playAlarmTone() {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val tone = RingtoneManager.getRingtone(context, uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                tone?.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            }
            activeRingtone = tone
            tone?.play()
        } catch (_: Exception) { }
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    companion object {
        // ... --- ...
        val MORSE_SOS_PATTERN = longArrayOf(
            0,
            150, 150, 150, 150, 150, 400,
            450, 150, 450, 150, 450, 400,
            150, 150, 150, 150, 150
        )
    }
}
