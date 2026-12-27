/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.model.AndroidWaveform

/** What [Player] asks of the vibration motor. */
interface Motor {
  /** `false` on a device without a vibrator. */
  val isAvailable: Boolean

  /** Whether what [prepare] is given is felt with its frequency. */
  val hasFrequency: Boolean

  /**
   * Gets a rendered clip ready to be pressed: its [envelope] where the phone takes it, else its
   * [waveform]. `null` when nothing of it can be played.
   */
  fun prepare(waveform: AndroidWaveform, envelope: AndroidPwle?, lengthMs: Int): MotorVoice?
}

interface MotorVoice {
  /** Whether it plays an envelope, which carries no emphasis. */
  val leavesEmphasisOut: Boolean

  /**
   * From the beginning; with [repeats] the system repeats it after the clip's length. A waveform
   * that is played once stops after [firstMs], where given and what is left is still strong; an
   * envelope is always whole.
   */
  fun play(repeats: Boolean, firstMs: Int? = null)

  fun stop()
}
