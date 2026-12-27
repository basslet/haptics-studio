/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// One stretch of a clip at one strength, 0 to 1. A strength of 0 is silence.
struct Step {
  let ms: Int
  let strength: Float

  init(_ ms: Int, _ strength: Float) {
    self.ms = ms
    self.strength = strength
  }
}

/// A pattern written in code. Haptics and sound are both made from its steps, and the Android app
/// has the same clips, so that the two platforms are asked for the same thing.
struct Clip: Hashable {
  let name: String
  let steps: [Step]

  var seconds: Double { Double(steps.reduce(0) { $0 + $1.ms }) / 1000 }

  /// Where a hit starts: a felt step at the start or after silence, in seconds from the start.
  var onsets: [(seconds: Double, strength: Float)] {
    var at = 0
    var last: Float = 0
    var found: [(Double, Float)] = []
    for step in steps {
      if step.strength > 0, last == 0 { found.append((Double(at) / 1000, step.strength)) }
      last = step.strength
      at += step.ms
    }
    return found
  }

  static func == (a: Clip, b: Clip) -> Bool { a.name == b.name }
  func hash(into hasher: inout Hasher) { hasher.combine(name) }

  static let all = [
    // The force is in the first 30 to 40 ms; the rest is the weak tail of a real click. Use this
    // one to count hits: it has one onset.
    Clip(
      name: "Click",
      steps: [
        Step(10, 1), Step(10, 0.8), Step(10, 0.5), Step(10, 0.15), Step(20, 0.1), Step(10, 0.06),
        Step(10, 0.03), Step(10, 0.02), Step(20, 0.01),
      ]),
    // Is the second click still there, and as strong as the first?
    Clip(
      name: "Two clicks",
      steps: [Step(10, 1), Step(10, 0.6), Step(20, 0), Step(10, 1), Step(10, 0.6)]),
    // Does anything hum between the hits?
    Clip(name: "Long silences", steps: [Step(20, 1), Step(1000, 0), Step(20, 1), Step(1000, 0)]),
    // Middle strengths only, which show how a phone scales a strength.
    Clip(
      name: "Middle strength",
      steps: Array(
        repeating: [Step(60, 0.45), Step(40, 0.35), Step(60, 0.4), Step(40, 0)], count: 5
      ).flatMap { $0 }),
  ]
}
