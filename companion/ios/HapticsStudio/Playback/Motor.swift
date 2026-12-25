/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// What `Player` asks of the vibration motor.
protocol Motor: AnyObject {
  /// `false` on a device without haptics.
  var isAvailable: Bool { get }
  /// The system stopped or reset the engine: whatever played is over.
  var onStopped: (() -> Void)? { get set }
  /// The motor has fresh engines: what was prepared can be made ready on them.
  var onRenewed: (() -> Void)? { get set }
  /// Gets a rendered clip ready to be pressed; `nil` when nothing of it can be played.
  func prepare(_ ahap: Ahap, lengthMs: Int) -> (any MotorVoice)?
}

protocol MotorVoice: AnyObject {
  /// Makes what a press needs, so that the press does not wait for it.
  func warmUp()
  /// From the beginning; with `repeats` the system repeats it after the clip's length.
  func play(repeats: Bool)
  func stop()
}
