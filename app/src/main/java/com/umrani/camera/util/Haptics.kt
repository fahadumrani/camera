package com.umrani.camera.util

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.umrani.camera.data.MetaStore

/**
 * Subtle iPhone-like haptics. Every effect is short and quiet, and every call
 * checks the persisted user setting first (Settings screen ON/OFF switch).
 */
object Haptics {

    private fun vibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager =
                context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun pulse(context: Context, millis: Long, amplitude: Int) {
        if (!MetaStore.hapticsEnabled(context)) return
        val vib = vibrator(context) ?: return
        if (!vib.hasVibrator()) return
        val amp = if (vib.hasAmplitudeControl()) amplitude else VibrationEffect.DEFAULT_AMPLITUDE
        vib.vibrate(VibrationEffect.createOneShot(millis, amp))
    }

    /** Shutter press: one short firm tap. */
    fun shutter(context: Context) = pulse(context, 18, 90)

    /** Mode change / zoom stop: very light tick. */
    fun tick(context: Context) = pulse(context, 10, 45)

    /** Focus lock: slightly longer confirmation tap. */
    fun lock(context: Context) = pulse(context, 24, 70)

    /** Recording start/stop: double-feel via one 30ms pulse. */
    fun record(context: Context) = pulse(context, 30, 80)
}

/** Shared bus so MainActivity can forward volume-key presses to the camera screen. */
object VolumeKeyBus {
    @Volatile
    var onVolumeKey: (() -> Unit)? = null
}
