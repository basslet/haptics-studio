/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RequiresApi
import androidx.core.util.size

private val EFFECTS =
    intArrayOf(
        VibrationEffect.EFFECT_CLICK,
        VibrationEffect.EFFECT_DOUBLE_CLICK,
        VibrationEffect.EFFECT_TICK,
        VibrationEffect.EFFECT_HEAVY_CLICK,
    )

private val PRIMITIVES =
    intArrayOf(
        Composition.PRIMITIVE_CLICK,
        Composition.PRIMITIVE_THUD,
        Composition.PRIMITIVE_SPIN,
        Composition.PRIMITIVE_QUICK_RISE,
        Composition.PRIMITIVE_SLOW_RISE,
        Composition.PRIMITIVE_QUICK_FALL,
        Composition.PRIMITIVE_TICK,
        Composition.PRIMITIVE_LOW_TICK,
    )

val modelNameOfThisPhone: String
  get() = modelName(Build.MANUFACTURER, Build.MODEL)

/** Asks the system; [hasVibrator] is what the motor reports. */
fun readReport(context: Context, hasVibrator: Boolean): PhoneReport {
  val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
  val sdk = Build.VERSION.SDK_INT
  return PhoneReport(
      model = modelNameOfThisPhone,
      release = Build.VERSION.RELEASE,
      sdk = sdk,
      isSaving = context.getSystemService(PowerManager::class.java).isPowerSaveMode,
      hasVibrator = hasVibrator,
      hasStrengthControl = vibrator.hasAmplitudeControl(),
      hasHapticSound = AudioManager.isHapticPlaybackSupported(),
      resonanceHz = if (Build.VERSION.SDK_INT >= 34) vibrator.resonantFrequency else null,
      qFactor = if (Build.VERSION.SDK_INT >= 34) vibrator.qFactor else null,
      envelopes = if (Build.VERSION.SDK_INT >= 36) envelopes(vibrator) else null,
      output = if (Build.VERSION.SDK_INT >= 36) output(vibrator) else null,
      effects = vibrator.areEffectsSupported(*EFFECTS).toList(),
      primitives = vibrator.arePrimitivesSupported(*PRIMITIVES).toList(),
  )
}

@RequiresApi(36)
private fun envelopes(vibrator: Vibrator): Envelopes {
  val supported = vibrator.areEnvelopeEffectsSupported()
  // Null or all 0 where envelopes are not supported.
  val info = if (supported) vibrator.envelopeEffectInfo else null
  return Envelopes(
      supported,
      info?.maxSize ?: 0,
      info?.minControlPointDurationMillis ?: 0,
      info?.maxControlPointDurationMillis ?: 0,
      info?.maxDurationMillis ?: 0,
  )
}

@RequiresApi(36)
private fun output(vibrator: Vibrator): Output? {
  val profile = vibrator.frequencyProfile ?: return null
  val at = profile.frequenciesOutputAcceleration
  return Output(
      profile.minFrequencyHz,
      profile.maxFrequencyHz,
      profile.maxOutputAccelerationGs,
      (0 until at.size).map { at.keyAt(it) to at.valueAt(it) },
  )
}
