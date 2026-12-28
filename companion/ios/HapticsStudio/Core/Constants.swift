/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// The values of the design that tests on real phones may change.
nonisolated enum Constants {
  /// A screen whose shorter side reaches this is an unfolded phone's.
  static let unfoldedSide = 600.0
  static let barCount = 72
  static let barsPerDot = 3
  /// A full turn of the ring for a shorter clip, outside Loop.
  static let shortTurnMs = 1000
  static let minLitMs = 300.0
  /// A release this soon after the press that stopped a one-shot starts it again.
  static let holdToStopMs = 400.0
  /// From this length on a press stops a playing one-shot.
  static let stoppableLengthMs = 1000
  static let scrollStepsPerTurn = 12
  static let minHitGapMs = 50.0
  /// How far a swipe on the clip name goes before it changes the clip, in points.
  static let swipeDistance = 40.0
  static let minRangeWidthPercent = 10.0
  /// "Full or nothing" switches to full at this strength.
  static let fullStrengthFrom = 0.02
  /// A strength, 0 to 1: anything below it is silent.
  static let silentBelow = 1.0 / 255
}
