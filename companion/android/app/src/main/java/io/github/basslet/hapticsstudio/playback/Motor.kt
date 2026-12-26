/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticsstudio.model.AndroidWaveform

/** What [Player] asks of the vibration motor. */
interface Motor {
  /** `false` on a device without a vibrator. */
  val isAvailable: Boolean

  /** Whether what [prepare] is given is felt with its frequency. */
  val hasFrequency: Boolean

  /** Gets a rendered clip ready to be pressed; `null` when nothing of it can be played. */
  fun prepare(waveform: AndroidWaveform, lengthMs: Int): MotorVoice?
}

interface MotorVoice {
  /** From the beginning; with [repeats] the system repeats it after the clip's length. */
  fun play(repeats: Boolean)

  fun stop()
}
