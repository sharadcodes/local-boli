package `in`.sharadraj.localboli.service

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import `in`.sharadraj.localboli.data.SettingsStore
import `in`.sharadraj.localboli.data.Strength

/** How keys feel and sound. */
class Feel(context: Context, private val settings: SettingsStore) {
    @Suppress("DEPRECATION") // its successor came with Android 12 and does the same
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    private val audio = context.getSystemService(AudioManager::class.java)

    fun tick(v: View, long: Boolean = false) {
        if (!settings.now.haptics) return
        when (val s = settings.now.keyVibration) {
            Strength.Medium -> v.performHapticFeedback(if (long) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.KEYBOARD_TAP)
            else -> vibrator?.vibrate(
                if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(if (s == Strength.Strong) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_TICK)
                else VibrationEffect.createOneShot(if (s == Strength.Strong) 28L else 8L, VibrationEffect.DEFAULT_AMPLITUDE),
            )
        }
    }

    /** As loud as chosen, within the phone's volume for its own sounds. */
    fun sound(act: Act) {
        val volume = when (settings.now.keySound) { null -> return; Strength.Soft -> 0.08f; Strength.Medium -> 0.3f; Strength.Strong -> 1f }
        audio.playSoundEffect(
            when (act) {
                Act.Delete -> AudioManager.FX_KEYPRESS_DELETE
                Act.Space -> AudioManager.FX_KEYPRESS_SPACEBAR
                Act.Enter -> AudioManager.FX_KEYPRESS_RETURN
                else -> AudioManager.FX_KEYPRESS_STANDARD
            },
            volume,
        )
    }
}
