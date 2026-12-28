/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// The steps and the grip of Scroll. Degrees run clockwise from 3 o'clock.
nonisolated struct Dial: Equatable, Sendable {
  /// 0 to under 360.
  var grip: Double
  /// Step `i` sits at `30 * i` degrees: 0 not drawn, 1 drawn, 2 bright.
  var steps: [Int]
  var arrows: Bool

  init(gripDeg: Double, turned: Bool) {
    let wrapped = gripDeg.truncatingRemainder(dividingBy: 360)
    let grip = wrapped < 0 ? wrapped + 360 : wrapped
    self.grip = grip
    steps = (0..<Constants.scrollStepsPerTurn).map { index in
      let apart = abs(Double(index) * 360 / Double(Constants.scrollStepsPerTurn) - grip)
      let distance = min(apart, 360 - apart)
      // Before the first turn the arrows take the place of the steps beside the grip.
      if !turned { return distance <= 40 ? 0 : 1 }
      return distance < 62 ? 2 : 1
    }
    arrows = !turned
  }
}
