/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// What `Player` asks of the loudspeaker.
protocol Sound: AnyObject {
  /// An interruption, unplugged headphones or a reset: whatever played is over.
  var onInterrupted: (() -> Void)? { get set }
  var isVolumeZero: Bool { get }
  var onVolumeChange: (() -> Void)? { get set }
  /// Gets a sound ready to be pressed, ending at `trimAt` seconds; `nil` when it cannot be read.
  func prepare(_ url: URL, trimAt: Double?) -> (any SoundVoice)?
}

protocol SoundVoice: AnyObject {
  /// From the beginning. With `everyMs` it repeats with that period, cut or filled with silence;
  /// without it `done` follows once it has been heard. `false` when it cannot play now.
  func play(everyMs: Int?, done: @escaping @MainActor () -> Void) -> Bool
  func stop()
}
