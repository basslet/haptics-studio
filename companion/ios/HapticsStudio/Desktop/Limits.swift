/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// What the app takes from a desktop at most; the desktop is not trusted.
nonisolated enum Limits {
  static let clips = 5000
  static let computers = 20
  /// Characters of a name or an id.
  static let text = 1024
  /// Bytes of one clip's `haptic` JSON.
  static let haptic = 5_000_000
  /// Bytes of one rendering.
  static let rendering = 10_000_000
  /// Bytes of one sound. The desktop limits a sound to 10 minutes, not by size: in stereo at
  /// 48 kHz that fits with 16 and 24 bits, not with 32.
  static let sound = 200_000_000
  static let cachedSounds = 1_000_000_000
  /// Bytes of all renderings held in memory.
  static let renderings = 200_000_000
}

/// Waits of the connection, in ms.
nonisolated enum Timing {
  static let connectMs = 10_000
  /// A reply that has not come by then is asked for again.
  static let replyMs = 15_000
  static let tries = 3
  /// A sound is one long reply, and the desktop that knows `protocol=2` never loses one.
  static let soundMs = 120_000
  static let firstRetryMs = 1000
  static let longestRetryMs = 30_000
  /// A pick the desktop does not report back is forgotten after this.
  static let pickMs = 5000
  /// Looking this long without an answer, the app says that no computer was found.
  static let searchMs = 6000
  /// A connection lost for longer than this is said on Play; a shorter loss passes quietly.
  static let lostNoteMs = 3000
  /// Clips whose pieces are asked for at the same time.
  static let clipsAtOnce = 3
}
