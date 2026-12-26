/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

/** What the app takes from a desktop at most; the desktop is not trusted. */
object Limits {
  const val CLIPS = 5000
  const val COMPUTERS = 20

  /** Characters of a name or an id. */
  const val TEXT = 1024

  /** Characters of one clip's `haptic` JSON. */
  const val HAPTIC = 5_000_000

  /** Steps of one rendering; an hour in steps of 10 ms has 360,000. */
  const val STEPS = 1_000_000

  /** Characters of one message, and how deep its brackets may go. */
  const val MESSAGE = 30_000_000
  const val DEPTH = 32

  /**
   * Bytes of one sound. The desktop limits a sound to 10 minutes, not by size: in stereo at 48 kHz
   * that fits with 16 and 24 bits, not with 32.
   */
  const val SOUND = 200_000_000
  const val CACHED_SOUNDS = 1_000_000_000L

  /** Points and steps of all clips held in memory. */
  const val HELD = 4_000_000
}

/** Waits of the connection, in ms. */
object Timing {
  const val CONNECT_MS = 10_000

  /** A reply that has not come by then is asked for again. */
  const val REPLY_MS = 15_000
  /** The wait while a sound is on its way: a long one takes its time and holds up what follows. */
  const val SOUND_MS = 60_000
  const val TRIES = 3
  const val FIRST_RETRY_MS = 1000
  const val LONGEST_RETRY_MS = 30_000

  /** A pick the desktop does not report back is forgotten after this. */
  const val PICK_MS = 5000

  /** Looking this long without an answer, the app says that no computer was found. */
  const val SEARCH_MS = 6000

  /** A connection lost for longer than this is said on Play; a shorter loss passes quietly. */
  const val LOST_NOTE_MS = 3000

  /** Clips whose pieces are asked for at the same time. */
  const val CLIPS_AT_ONCE = 3
}
