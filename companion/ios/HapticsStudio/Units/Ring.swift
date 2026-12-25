/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// The ring of a clip: its bars and emphasis dots.
nonisolated struct Ring: Equatable, Sendable {
  struct Bar: Equatable, Sendable {
    var height: Double
    var hue: Int
    var lit: Bool
  }
  struct Dot: Equatable, Sendable {
    var bar: Int
    var strength: Double
  }
  /// `nil` is "after the end".
  var bars: [Bar?]
  var dots: [Dot]

  /// `elapsedMs` is the time since the start, `nil` when nothing plays.
  init(shape: Shape, mode: PlayMode, elapsedMs: Double?) {
    let length = Double(shape.lengthMs)
    let turn = mode == .loop ? length : max(length, Double(Constants.shortTurnMs))
    let count =
      length > 0 ? max(1, Int((Double(Constants.barCount) * length / turn).rounded())) : 0
    bars = (0..<Constants.barCount).map { index in
      guard index < count else { return nil }
      let from = Double(index) * length / Double(count)
      let to = Double(index + 1) * length / Double(count)
      let inside = shape.amplitude.filter { $0.ms >= from && $0.ms <= to }.map(\.value)
      let ends = [shape.amplitude.value(at: from), shape.amplitude.value(at: to)]
      return Bar(
        height: (ends + inside).max() ?? 0,
        hue: min(5, Int(shape.frequency.value(at: (from + to) / 2) * 6)),
        lit: Self.isLit(from: from, length: length, loops: mode == .loop, elapsedMs: elapsedMs))
    }
    dots = Self.dots(shape.emphasis, length: length, count: count)
  }

  private static func isLit(
    from: Double, length: Double, loops: Bool, elapsedMs: Double?
  ) -> Bool {
    guard let elapsedMs, elapsedMs >= from else { return false }
    if !loops {
      return elapsedMs < length || elapsedMs - from < Constants.playedBarLitMs
    }
    let inTurn = elapsedMs.truncatingRemainder(dividingBy: length)
    if inTurn >= from { return true }
    // Passed last in the turn before.
    return elapsedMs >= length && inTurn + length - from < Constants.playedBarLitMs
  }

  /// At most one dot in three bars: the strongest, the earliest of equals.
  private static func dots(_ emphasis: [Shape.Emphasis], length: Double, count: Int) -> [Dot] {
    guard count > 0 else { return [] }
    var best: [Int: Dot] = [:]
    for point in emphasis {
      let bar = min(count - 1, Int(point.ms / length * Double(count)))
      let group = bar / Constants.barsPerDot
      if point.amplitude > best[group]?.strength ?? -1 {
        best[group] = Dot(bar: bar, strength: point.amplitude)
      }
    }
    return best.values.sorted { $0.bar < $1.bar }
  }
}
