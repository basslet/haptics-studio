/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// The values of the plan that tests on real phones may change.
nonisolated enum Constants {
  static let barCount = 72
  static let barsPerDot = 3
  /// A full turn of the ring for a shorter clip, outside Loop.
  static let shortTurnMs = 1000
  static let playedBarLitMs = 300.0
  /// A release this soon after the press that stopped a one-shot starts it again.
  static let tapOrHoldMs = 400.0
  /// From this length on a press stops a playing one-shot.
  static let longClipMs = 1000
  static let scrollSteps = 12
  static let scrollGapMs = 50.0
  /// How far a swipe on the clip name goes before it changes the clip, in points.
  static let swipePoints = 40.0
  static let rangeGapPercent = 10.0
  /// "Full or nothing" switches to full at this strength.
  static let fullStrength = 0.02
}
