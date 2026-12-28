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
import io.github.basslet.hapticssdk.HapticsSdk
import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.model.AndroidWaveform
import io.github.basslet.hapticsstudio.units.Constants
import io.github.basslet.hapticsstudio.units.Shape
import io.github.basslet.hapticsstudio.units.toHaptic
import org.json.JSONObject

private fun vibrator(context: Context): Vibrator =
    context.getSystemService(VibratorManager::class.java).defaultVibrator

/**
 * Media usage: the phone's media vibration setting applies, not the one for touch feedback. Android
 * 12 has no such vibration usage: it takes the audio attributes, and counts a short vibration as
 * touch feedback all the same, which [pastTouchLength] prevents.
 */
private fun Vibrator.play(wave: AndroidWaveform, repeat: Int) {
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
private fun envelopeLimits(vibrator: Vibrator): EnvelopeLimits? {
  if (Build.VERSION.SDK_INT < 36 || !vibrator.areEnvelopeEffectsSupported()) return null
  val range =
      vibrator.frequencyProfile?.getFrequencyRange(Constants.sharpnessRangeG) ?: return null
  return EnvelopeLimits(
      vibrator.envelopeEffectInfo.maxControlPointDurationMillis, range.lower..range.upper)
}

/**
 * The phone's vibrator. [vibrate] takes a waveform and its repeat index, -1 for once;
 * [vibrateEnvelope] takes an envelope and whether it repeats. [render] is the Haptics SDK's.
 */
class SystemMotor
internal constructor(
    override val isAvailable: Boolean,
    private val hasAmplitudeControl: Boolean,
    private val vibrate: (AndroidWaveform, Int) -> Unit,
    private val cancel: () -> Unit,
    private val limits: EnvelopeLimits? = null,
    private val vibrateEnvelope: (FittedEnvelope, Boolean) -> Unit = { _, _ -> },
    private val render: (haptic: String, target: String) -> String? = HapticsSdk::render,
) : Motor {
  private constructor(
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

  // shortcut: renders on the main thread. In a debug build on an emulator, opening Rain repeated to
  // 10 minutes with two neighbours as long took 1.1 s, and 60,000 hits in each 4 s; twice that with
  // a simpler phone. It moves off this thread when the player moves into the SDK.
  override fun prepare(shape: Shape, envelopeAllowed: Boolean): MotorVoice? {
    if (!isAvailable || shape.lengthMs <= 0) return null
    val haptic = shape.toHaptic().toString()
    val envelope = limits?.takeIf { envelopeAllowed }?.let { envelope(haptic, shape.lengthMs, it) }
    return envelope?.let(::EnvelopeVoice) ?: waveform(haptic, shape.lengthMs)?.let(::WaveformVoice)
  }

  private fun envelope(haptic: String, lengthMs: Int, limits: EnvelopeLimits): FittedEnvelope? {
    val points = render(haptic, "envelope") ?: return null
    // One brace for each point and one around them. Reading very many takes seconds, and
    // `fitEnvelope`, which can leave out the first, would refuse them.
    if (points.count { it == '{' } > MAX_STEPS + 2) return null
    return fitEnvelope(AndroidPwle.fromJson(JSONObject(points)), lengthMs.toLong(), limits)
  }

  private fun waveform(haptic: String, lengthMs: Int): AndroidWaveform? {
    val steps = render(haptic, "waveform") ?: return null
    return fitted(AndroidWaveform.fromJson(JSONObject(steps)), lengthMs, hasAmplitudeControl)
  }

  private inner class EnvelopeVoice(private val envelope: FittedEnvelope) : MotorVoice {
    // Only a loop needs the silence at the end.
    private val once = envelope.untilLastFelt()

    override val isEnvelope = true

    override fun play(repeats: Boolean, firstMs: Int?) =
        vibrateEnvelope(if (repeats) envelope else once, repeats)

    override fun stop() = cancel()
  }

  private inner class WaveformVoice(private val wave: AndroidWaveform) : MotorVoice {
    private val once = untilLastFelt(wave)

    override val isEnvelope = false

    override fun play(repeats: Boolean, firstMs: Int?) {
      if (repeats) {
        if (once.timings.isNotEmpty()) vibrate(wave, 0)
        return
      }
      val played = firstMs?.let { cut(once, it) } ?: once
      if (played.timings.isNotEmpty()) vibrate(played, -1)
    }

    override fun stop() = cancel()
  }
}
