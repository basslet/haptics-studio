/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

/**
 * A sound file: a path in the app's assets, or one on the phone. A file is replaced as a whole
 * (written beside it and renamed over it) and never rewritten: a long sound is read while it plays.
 */
data class SoundSource(val path: String, val inAssets: Boolean)

/** What [Player] asks of the loudspeaker. */
interface Sound {
  /** Audio focus lost or headphones unplugged: whatever played is over. */
  var onInterrupted: (() -> Unit)?

  /** The media volume. */
  val isVolumeZero: Boolean
  var onVolumeChange: (() -> Unit)?

  /**
   * Gets a sound ready to be pressed, ending at [trimAt] seconds (`null` or 0 is no trim), for a
   * clip [lengthMs] long; `null` when it cannot be read. It does not wait for the sound to be
   * decoded.
   */
  fun prepare(source: SoundSource, trimAt: Double?, lengthMs: Int): SoundVoice?
}

interface SoundVoice {
  /** Waits until a press can be heard; `false` when the sound turns out unreadable. */
  fun awaitReady(): Boolean = true

  /** Calls [then] with [awaitReady]'s answer, without holding the caller while that takes. */
  fun whenReady(then: (Boolean) -> Unit) = then(awaitReady())

  /**
   * From the beginning. With [everyMs] it repeats with that period, cut or filled with silence;
   * without it [done] follows once it has been heard. `false` when it cannot play now.
   */
  fun play(everyMs: Int?, done: () -> Unit): Boolean

  fun stop()

  /** It is never played again. */
  fun release()
}
