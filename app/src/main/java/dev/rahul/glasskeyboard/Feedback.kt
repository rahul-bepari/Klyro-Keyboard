package dev.rahul.glasskeyboard

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator

/** A short crisp tap and a soft click for each key press. */
class Feedback(context: Context) {
    private val app = context.applicationContext
    @Suppress("DEPRECATION")
    private val vibrator = app.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    init { audio.loadSoundEffects() }

    fun key(type: Type) {
        if (Vault.get(app, "haptic", 1) == 1) tap(Vault.get(app, "strength", 50))
        if (Vault.get(app, "sound", 0) == 1) {
            val effect = when (type) {
                Type.DELETE -> AudioManager.FX_KEYPRESS_DELETE
                Type.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
                Type.ENTER -> AudioManager.FX_KEYPRESS_RETURN
                else -> AudioManager.FX_KEYPRESS_STANDARD
            }
            audio.playSoundEffect(effect, Vault.get(app, "volume", 40) / 100f)
        }
    }

    private fun tap(strength: Int) {
        if (!vibrator.hasVibrator()) return
        val level = strength.coerceIn(10, 100) / 100f
        try {
            if (Build.VERSION.SDK_INT >= 30 &&
                vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                vibrator.vibrate(VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, level).compose())
            } else {
                // Phones without tuned effects: one very short pulse.
                val strong = if (vibrator.hasAmplitudeControl()) (level * 255).toInt()
                    else VibrationEffect.DEFAULT_AMPLITUDE
                vibrator.vibrate(VibrationEffect.createOneShot(6 + (level * 14).toLong(), strong))
            }
        } catch (e: Exception) { } // a phone that refuses must not stop typing
    }
}
