/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import io.github.basslet.hapticsstudio.model.AndroidWaveform

private fun vibrator(context: Context): Vibrator =
    context.getSystemService(VibratorManager::class.java).defaultVibrator

/**
 * Media usage: the phone's media vibration setting applies, not the one for touch feedback. Android
 * 12 has no such vibration usage and takes the audio attributes instead.
 */
private fun Vibrator.play(effect: VibrationEffect) {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
  } else {
    @Suppress("DEPRECATION")
    vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
  }
}

/** The phone's vibrator. [vibrate] takes a waveform and its repeat index, -1 for once. */
class SystemMotor(
    override val isAvailable: Boolean,
    private val hasAmplitudeControl: Boolean,
    private val vibrate: (AndroidWaveform, Int) -> Unit,
    private val cancel: () -> Unit,
) : Motor {
  private constructor(
      vibrator: Vibrator
  ) : this(
      vibrator.hasVibrator(),
      vibrator.hasAmplitudeControl(),
      { wave, repeat ->
        vibrator.play(VibrationEffect.createWaveform(wave.timings, wave.amplitudes, repeat))
      },
      vibrator::cancel,
  )

  constructor(context: Context) : this(vibrator(context))

  override fun prepare(waveform: AndroidWaveform, lengthMs: Int): MotorVoice? {
    if (!isAvailable || lengthMs <= 0) return null
    val wave = fitted(waveform, lengthMs, hasAmplitudeControl)
    return object : MotorVoice {
      override fun play(repeats: Boolean) = vibrate(wave, if (repeats) 0 else -1)

      override fun stop() = cancel()
    }
  }
}
