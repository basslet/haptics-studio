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
import androidx.annotation.RequiresApi
import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.model.AndroidWaveform
import io.github.basslet.hapticsstudio.units.Constants

private fun vibrator(context: Context): Vibrator =
    context.getSystemService(VibratorManager::class.java).defaultVibrator

/**
 * Media usage: the phone's media vibration setting applies, not the one for touch feedback. Android
 * 12 has no such vibration usage: it takes the audio attributes, and counts a short vibration as
 * touch feedback all the same, which [pastTouchLength] prevents.
 */
internal fun Vibrator.play(wave: AndroidWaveform, repeat: Int) {
  fun effect(of: AndroidWaveform) =
      VibrationEffect.createWaveform(of.timings, of.amplitudes, repeat)
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    vibrate(effect(wave), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
  } else {
    @Suppress("DEPRECATION")
    vibrate(
        effect(pastTouchLength(wave, repeat)),
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build(),
    )
  }
}

/**
 * An envelope repeats as a whole, so Loop plays it like a waveform, without a timer of the app.
 *
 * Not `BasicEnvelopeBuilder`: it takes a felt intensity on a decibel scale, and a clip holds
 * amplitudes, so a strength of 0.43 was played as 0.12. This builder converts nothing.
 */
@RequiresApi(36)
private fun Vibrator.play(envelope: FittedEnvelope, repeats: Boolean, limits: EnvelopeLimits) {
  val builder = VibrationEffect.WaveformEnvelopeBuilder()
  builder.setInitialFrequencyHz(limits.hz(envelope.initialSharpness))
  envelope.points.forEach {
    builder.addControlPoint(it.amplitude, limits.hz(it.frequency), it.durationMs)
  }
  val once = builder.build()
  vibrate(
      if (repeats) VibrationEffect.createRepeatingEffect(once) else once,
      VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA),
  )
}

/**
 * What the vibrator takes as an envelope, `null` where it takes none or does not say at which
 * frequencies it can be felt: the phone then plays the waveform.
 */
internal fun envelopeLimits(vibrator: Vibrator): EnvelopeLimits? {
  if (Build.VERSION.SDK_INT < 36 || !vibrator.areEnvelopeEffectsSupported()) return null
  val range =
      vibrator.frequencyProfile?.getFrequencyRange(Constants.usableAccelerationG) ?: return null
  return EnvelopeLimits(
      vibrator.envelopeEffectInfo.maxControlPointDurationMillis, range.lower..range.upper)
}

/**
 * The phone's vibrator. [vibrate] takes a waveform and its repeat index, -1 for once;
 * [vibrateEnvelope] takes an envelope and whether it repeats.
 */
class SystemMotor
internal constructor(
    override val isAvailable: Boolean,
    private val hasAmplitudeControl: Boolean,
    private val vibrate: (AndroidWaveform, Int) -> Unit,
    private val cancel: () -> Unit,
    private val limits: EnvelopeLimits? = null,
    private val vibrateEnvelope: (FittedEnvelope, Boolean) -> Unit = { _, _ -> },
) : Motor {
  /** Without [limits] every clip plays as its waveform. */
  internal constructor(
      vibrator: Vibrator,
      limits: EnvelopeLimits? = envelopeLimits(vibrator),
  ) : this(
      vibrator.hasVibrator(),
      vibrator.hasAmplitudeControl(),
      vibrator::play,
      vibrator::cancel,
      limits,
      { envelope, repeats ->
        if (Build.VERSION.SDK_INT >= 36 && limits != null) vibrator.play(envelope, repeats, limits)
      },
  )

  constructor(context: Context) : this(vibrator(context))

  override val hasFrequency = isAvailable && limits != null

  override fun prepare(
      waveform: AndroidWaveform,
      envelope: AndroidPwle?,
      lengthMs: Int,
  ): MotorVoice? {
    if (!isAvailable || lengthMs <= 0) return null
    val wave = fitted(waveform, lengthMs, hasAmplitudeControl)
    val fittedEnvelope =
        limits?.let { of -> envelope?.let { fitEnvelope(it, lengthMs.toLong(), of) } }
    // Only a loop needs the silence at the end.
    val waveOnce = untilLastFelt(wave)
    val envelopeOnce = fittedEnvelope?.untilLastFelt()
    return object : MotorVoice {
      override val leavesEmphasisOut = fittedEnvelope != null

      override fun play(repeats: Boolean, firstMs: Int?) {
        val envelopeNow = if (repeats) fittedEnvelope else envelopeOnce
        if (envelopeNow != null) return vibrateEnvelope(envelopeNow, repeats)
        if (repeats) {
          if (waveOnce.timings.isNotEmpty()) vibrate(wave, 0)
          return
        }
        // What is left of a cut hit may end in silence, or hold nothing that is felt.
        val once = firstMs?.let { untilLastFelt(first(waveOnce, it)) } ?: waveOnce
        if (once.timings.isNotEmpty()) vibrate(once, -1)
      }

      override fun stop() = cancel()
    }
  }
}
