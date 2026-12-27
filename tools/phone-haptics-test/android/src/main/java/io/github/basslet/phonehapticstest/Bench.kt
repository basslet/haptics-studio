/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.phonehapticstest

import android.annotation.SuppressLint
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log

private const val TAG = "HapticTest"

/** Everything the app reports: `adb logcat -v time -s HapticTest`. */
fun log(line: String) {
  Log.i(TAG, line)
}

/** What the screen is set to when a button is pressed. */
class Choice(
    val clip: Clip,
    val way: Way,
    val offFromMs: Long,
    val sharpness: Float,
    val cancelsBefore: Boolean,
    val withSound: Boolean,
)

/** Fires the motor and writes every start to the log. */
class Bench(private val vibrator: Vibrator) {
  private val timer = Handler(Looper.getMainLooper())
  private var sound: Sound? = null

  fun stop() {
    timer.removeCallbacksAndMessages(null)
    vibrator.cancel()
    sound?.release()
    sound = null
  }

  /** The clip once or in a loop. */
  fun play(choice: Choice, repeats: Boolean) {
    stop()
    val effect = prepare(choice, repeats, if (repeats) "in a loop" else "once") ?: return
    timer.postDelayed(
        {
          val at = SystemClock.uptimeMillis()
          start(effect, repeats)
          log("started, called for ${SystemClock.uptimeMillis() - at} ms")
        },
        LEAD_MS)
  }

  /** [HITS] hits of the clip, [periodMs] apart. */
  fun hits(choice: Choice, periodMs: Int) {
    stop()
    val cancel = if (choice.cancelsBefore) "with" else "no"
    val effect =
        prepare(choice, repeats = false, "$HITS hits every $periodMs ms, $cancel cancel before")
            ?: return
    val first = SystemClock.uptimeMillis() + LEAD_MS
    for (hit in 0 until HITS) {
      val due = first + hit * periodMs
      timer.postAtTime(
          {
            val at = SystemClock.uptimeMillis()
            if (choice.cancelsBefore) vibrator.cancel()
            start(effect, repeats = false)
            val took = SystemClock.uptimeMillis() - at
            log("hit ${hit + 1} ${at - due} ms late, called for $took ms")
          },
          due)
    }
    timer.postAtTime({ log("run over") }, first + (HITS - 1L) * periodMs + choice.clip.lengthMs)
  }

  /** Two hits with [between], 0 or 1 of 255, for [gapMs] between them, in one waveform. */
  fun pair(gapMs: Int, between: Int) {
    stop()
    log("two hits of $PAIR_HIT_MS ms, $gapMs ms at $between between them")
    val wave =
        VibrationEffect.createWaveform(
            longArrayOf(PAIR_HIT_MS, gapMs.toLong(), PAIR_HIT_MS),
            intArrayOf(255, between, 255),
            -1)
    val at = SystemClock.uptimeMillis()
    vibrator.playAsMedia(wave)
    log("started, called for ${SystemClock.uptimeMillis() - at} ms")
  }

  /** Makes effect and sound ready and logs what is about to be played. */
  private fun prepare(choice: Choice, repeats: Boolean, what: String): Effect? {
    val off = if (choice.way == Way.WAVEFORM_OFF) " (0 from ${choice.offFromMs} ms)" else ""
    val with = if (choice.withSound) "with sound" else "motor alone"
    log("${choice.clip.name}, $what, ${choice.way.label}$off, $with")
    val effect =
        vibrator.effect(choice.clip, choice.way, choice.offFromMs, choice.sharpness, repeats)
    if (effect == null) {
      log("this phone cannot play ${choice.way.label}")
      return null
    }
    log("sent: ${effect.sent}")
    if (choice.withSound) sound = Sound(choice.clip)
    return effect
  }

  private fun start(effect: Effect, repeats: Boolean) {
    vibrator.playAsMedia(effect.effect)
    sound?.play(repeats)
  }

  companion object {
    /** The system's record keeps the last 20 vibrations one by one. */
    const val HITS = 20
    /** Until the sound's track is ready. */
    private const val LEAD_MS = 500L
    private const val PAIR_HIT_MS = 20L
  }
}

/** What the vibrator says about itself. */
// Lint does not see that the array holds the constants.
@SuppressLint("WrongConstant")
fun report(vibrator: Vibrator): String = buildString {
  appendLine("${Build.MANUFACTURER} ${Build.MODEL}, API level ${Build.VERSION.SDK_INT}")
  appendLine("vibrator: ${vibrator.hasVibrator()}")
  appendLine("amplitude control: ${vibrator.hasAmplitudeControl()}")
  if (Build.VERSION.SDK_INT >= 34) {
    appendLine("resonance: ${vibrator.resonantFrequency} Hz, Q factor ${vibrator.qFactor}")
  }
  if (Build.VERSION.SDK_INT >= 36) {
    val supported = vibrator.areEnvelopeEffectsSupported()
    appendLine("envelopes: $supported")
    if (supported) {
      val info = vibrator.envelopeEffectInfo
      appendLine(
          "envelope limits: ${info.maxSize} points, " +
              "${info.minControlPointDurationMillis} to ${info.maxControlPointDurationMillis} ms each")
    }
    vibrator.frequencyProfile?.let {
      appendLine(
          "frequencies: ${it.minFrequencyHz} to ${it.maxFrequencyHz} Hz, " +
              "at most ${it.maxOutputAccelerationGs} g")
    }
  } else {
    appendLine("envelopes: not before API level 36")
  }
  val primitives =
      mapOf(
          "CLICK" to VibrationEffect.Composition.PRIMITIVE_CLICK,
          "THUD" to VibrationEffect.Composition.PRIMITIVE_THUD,
          "SPIN" to VibrationEffect.Composition.PRIMITIVE_SPIN,
          "QUICK_RISE" to VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
          "SLOW_RISE" to VibrationEffect.Composition.PRIMITIVE_SLOW_RISE,
          "QUICK_FALL" to VibrationEffect.Composition.PRIMITIVE_QUICK_FALL,
          "TICK" to VibrationEffect.Composition.PRIMITIVE_TICK,
          "LOW_TICK" to VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
      )
  val durations = vibrator.getPrimitiveDurations(*primitives.values.toIntArray())
  append("primitives: ")
  append(
      primitives.keys.zip(durations.toList()).joinToString {
        (name, ms) -> if (ms > 0) "$name ${ms}ms" else "$name no"
      })
}
