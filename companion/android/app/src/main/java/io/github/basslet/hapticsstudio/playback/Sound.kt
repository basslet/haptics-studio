/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

/** A sound file: a path in the app's assets, or one on the phone. */
data class SoundSource(val path: String, val inAssets: Boolean)

/** What [Player] asks of the loudspeaker. */
interface Sound {
  /** Audio focus lost or headphones unplugged: whatever played is over. */
  var onInterrupted: (() -> Unit)?

  /** The media volume. */
  val isVolumeZero: Boolean
  var onVolumeChange: (() -> Unit)?

  /**
   * Gets a sound ready to be pressed, ending at [trimAt] seconds, for a clip [lengthMs] long;
   * `null` when it cannot be read.
   */
  fun prepare(source: SoundSource, trimAt: Double?, lengthMs: Int): SoundVoice?
}

interface SoundVoice {
  /**
   * From the beginning. With [everyMs] it repeats with that period, cut or filled with silence;
   * without it [done] follows once it has been heard. `false` when it cannot play now.
   */
  fun play(everyMs: Int?, done: () -> Unit): Boolean

  fun stop()

  /** It is never played again. */
  fun release()
}
