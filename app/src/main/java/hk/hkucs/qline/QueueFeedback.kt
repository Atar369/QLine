package hk.hkucs.qline

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.os.Handler
import android.os.Looper

/** Audible and haptic cues for queue alerts. Failures are ignored: feedback is best-effort. */
object QueueFeedback {
    // pause, buzz, pause, buzz...
    private val NEAR_PATTERN = longArrayOf(0, 120, 100, 120)
    private val CALLED_PATTERN = longArrayOf(0, 300, 120, 300, 120, 600)

    fun play(context: Context, alert: QueueAlert) {
        vibrate(context, if (alert == QueueAlert.CALLED) CALLED_PATTERN else NEAR_PATTERN)
        chime(if (alert == QueueAlert.CALLED) listOf(ToneGenerator.TONE_PROP_ACK, ToneGenerator.TONE_PROP_BEEP2)
        else listOf(ToneGenerator.TONE_PROP_BEEP))
    }

    private fun vibrate(context: Context, pattern: LongArray) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
        }
    }

    private fun chime(tones: List<Int>) {
        runCatching {
            val generator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
            val handler = Handler(Looper.getMainLooper())
            tones.forEachIndexed { index, tone ->
                handler.postDelayed({ generator.startTone(tone, 350) }, index * 450L)
            }
            handler.postDelayed({ generator.release() }, tones.size * 450L + 500L)
        }
    }
}
