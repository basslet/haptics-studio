/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticsstudio.model.AndroidWaveform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SystemMotorTest {
  private val calls = mutableListOf<String>()
  private val wave = AndroidWaveform(intArrayOf(3, 90), longArrayOf(10, 10))

  private fun motor(vibrator: Boolean, amplitudeControl: Boolean) =
      SystemMotor(
          vibrator,
          amplitudeControl,
          { w, repeat ->
            calls.add("${w.amplitudes.toList()} ${w.timings.toList()} repeat $repeat")
          },
          { calls.add("cancel") },
      )

  @Test
  fun playsRepeatsWithTheWaveformsIndexAndCancels() {
    val voice = motor(vibrator = true, amplitudeControl = true).prepare(wave, 20)!!
    voice.play(repeats = false)
    voice.play(repeats = true)
    voice.stop()
    assertEquals(
        listOf("[3, 90] [10, 10] repeat -1", "[3, 90] [10, 10] repeat 0", "cancel"), calls)
  }

  @Test
  fun noVibratorIsNoError() {
    val motor = motor(vibrator = false, amplitudeControl = false)
    assertFalse(motor.isAvailable)
    assertNull(motor.prepare(wave, 20))
  }

  @Test
  fun noAmplitudeControlTurnsTheMotorOnAndOff() {
    motor(vibrator = true, amplitudeControl = false).prepare(wave, 20)!!.play(repeats = false)
    assertEquals(listOf("[0, 255] [10, 10] repeat -1"), calls)
  }
}
