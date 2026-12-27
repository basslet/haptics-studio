/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.os.Bundle
import io.github.basslet.hapticsstudio.playback.RenderedClip
import io.github.basslet.hapticsstudio.units.Emphasis
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Phone
import io.github.basslet.hapticsstudio.units.Point
import io.github.basslet.hapticsstudio.units.Shape
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Launch arguments of debug builds, the intent's extras, so that a test reaches a state and a
 * picture of it is the same every time.
 */
internal fun PlayModel.launch(extras: Bundle) {
  // A test says what the device is: an emulator's volume and motor are the Mac's.
  if (extras.getBoolean("uiTest")) {
    hasHaptics = !extras.getBoolean("noHaptics")
    forcedVolumeZero = extras.getBoolean("volumeOff")
    // As the mockups have it; a phone of this build plays no frequency.
    hasFrequency = !extras.getBoolean("noFrequency")
    if (extras.getBoolean("madeUpPhone")) madeUpReport = madeUpPhone
  }
  if (extras.getBoolean("testClips")) {
    show(listOf(ClipSection(null, clips + testClips(clips.first()))), clip?.id)
  }
  extras.getString("phone")?.let { pick(Phone.valueOf(it)) }
  extras.getString("clip")?.let(::open)
  extras.getString("mode")?.let { mode = Mode.valueOf(it) }
  if (extras.containsKey("elapsedMs")) {
    stopAt(extras.getInt("elapsedMs").toLong(), extras.getBoolean("halt"))
  }
  if (extras.containsKey("gripDeg")) {
    turnedTo(extras.getInt("gripDeg").toDouble(), extras.getInt("gapMs"))
  }
}

/** A state for a picture: nothing runs, and the clock of the ring stands still. */
private fun PlayModel.stopAt(elapsedMs: Long, halt: Boolean) {
  frozenMs = elapsedMs
  lit = if (halt) null else clip?.let { Lit(Trigger.PLAY, now() - elapsedMs, it) }
  playing = Trigger.PLAY.takeIf { !halt }
  halted = Trigger.PLAY.takeIf { halt }
}

private fun PlayModel.turnedTo(degrees: Double, gap: Int) {
  gripDeg = degrees
  turned = true
  gapMs = gap.takeIf { it > 0 }
}

/** What the demos do not have: the lengths none, 50 ms and 30 s, and a clip without sound. */
private fun testClips(demo: RenderedClip) =
    listOf(
            Triple("empty", "new_clip", 0),
            Triple("toggle", "toggle", 50),
            Triple("engine", "engine_run", 30000),
            Triple("silent", "silent", 785),
        )
        .map { (id, name, ms) ->
          val at = List(101) { it / 100.0 }
          val shape =
              if (ms == 0) Shape(0, emptyList(), emptyList(), emptyList())
              else
                  Shape(
                      ms,
                      at.map { Point(it * ms, 0.3 + 0.6 * abs(sin(it * 23)) * abs(cos(it * 7))) },
                      at.map { Point(it * ms, 0.5 + 0.5 * sin(it * 9)) },
                      listOf(0.02, 0.3, 0.55, 0.8).map { Emphasis(it * ms, 1.0, 0.5) },
                  )
          RenderedClip(id, name, shape, demo.waveform, demo.withoutEmphasis, demo.sound.takeIf { id != "silent" })
        }

/** A phone that reports most things, as in the mockup: an emulator reports little. */
private val madeUpPhone =
    PhoneReport(
        model = "Google Pixel 9",
        release = "16",
        sdk = 36,
        isSaving = false,
        hasVibrator = true,
        hasStrengthControl = true,
        hasHapticSound = true,
        resonanceHz = 150f,
        qFactor = Float.NaN,
        envelopes = Envelopes(true, 16, 20, 1000, 16000),
        output =
            Output(
                60f,
                300f,
                1.2f,
                (60..300 step 10).map { it to 1.2f / (1 + ((it - 150) / 40f) * ((it - 150) / 40f)) }),
        effects = List(4) { EFFECT_YES },
        primitives = List(8) { true },
    )
