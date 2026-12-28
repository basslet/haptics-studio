/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// A clip's `haptic` JSON, as far as the app reads it: times in seconds, values 0 to 1.
nonisolated struct Haptic: Codable, Sendable {
  struct Signals: Codable, Sendable { var continuous: Continuous }
  struct Continuous: Codable, Sendable { var envelopes: Envelopes }
  struct Envelopes: Codable, Sendable {
    var amplitude: [Amplitude]?
    var frequency: [Frequency]?
  }
  struct Amplitude: Codable, Sendable {
    var time: Double
    var amplitude: Double
    var emphasis: Emphasis?
  }
  struct Emphasis: Codable, Sendable {
    var amplitude: Double
    var frequency: Double
  }
  struct Frequency: Codable, Sendable {
    var time: Double
    var frequency: Double
  }
  struct Version: Codable, Sendable { var major, minor, patch: Int }
  /// Written for the SDK, not read.
  var version: Version?
  var signals: Signals
}

/// The points of a clip, with times in ms. All lists are empty when the clip is.
nonisolated struct Shape: Equatable, Sendable {
  struct Point: Equatable, Sendable { var ms, value: Double }
  struct Emphasis: Equatable, Sendable { var ms, amplitude, frequency: Double }
  var lengthMs: Int
  var amplitude: [Point]
  var frequency: [Point]
  var emphasis: [Emphasis]
}

nonisolated extension Shape {
  /// `trimAt` is in seconds; `nil` or 0 is no trim.
  init(haptic: Haptic, trimAt: Double?) {
    let envelopes = haptic.signals.continuous.envelopes
    var amplitude = envelopes.amplitude ?? []
    var frequency = (envelopes.frequency ?? []).map { Point(ms: $0.time, value: $0.frequency) }
    // The only door a clip comes through: no unit behind it guards its numbers again.
    guard Self.isPossible(amplitude.map(\.time)), Self.isPossible(frequency.map(\.ms)) else {
      self.init(lengthMs: 0, amplitude: [], frequency: [], emphasis: [])
      return
    }
    amplitude = amplitude.map(Self.limited)
    frequency = frequency.map { Point(ms: $0.ms, value: Self.unit($0.value)) }
    if let trimAt, trimAt > 0 {
      let line = amplitude.map { Point(ms: $0.time, value: $0.amplitude) }
      amplitude = Self.cut(amplitude, at: trimAt, time: \.time) {
        Haptic.Amplitude(time: trimAt, amplitude: line.value(at: trimAt))
      }
      let whole = frequency
      frequency = Self.cut(frequency, at: trimAt, time: \.ms) {
        Point(ms: trimAt, value: whole.value(at: trimAt))
      }
    }
    let lengthMs = Int(((amplitude.last?.time ?? 0) * 1000 + 0.5).rounded(.down))
    guard lengthMs > 0, amplitude.first?.time != amplitude.last?.time else {
      self.init(lengthMs: 0, amplitude: [], frequency: [], emphasis: [])
      return
    }
    self.init(
      lengthMs: lengthMs,
      amplitude: amplitude.map { Point(ms: $0.time * 1000, value: $0.amplitude) },
      frequency: frequency.map { Point(ms: $0.ms * 1000, value: $0.value) },
      emphasis: amplitude.compactMap { point in
        point.emphasis.map {
          Emphasis(ms: point.time * 1000, amplitude: $0.amplitude, frequency: $0.frequency)
        }
      })
  }

  /// From 0 on, never back, at most an hour; `false` for a time that is not a number.
  private static func isPossible(_ seconds: [Double]) -> Bool {
    zip([0] + seconds, seconds).allSatisfy { $0 <= $1 } && (seconds.last ?? 0) <= 3600
  }

  private static func unit(_ value: Double) -> Double { min(1, max(0, value)) }

  private static func limited(_ point: Haptic.Amplitude) -> Haptic.Amplitude {
    var point = point
    point.amplitude = unit(point.amplitude)
    point.emphasis = point.emphasis.map {
      Haptic.Emphasis(amplitude: unit($0.amplitude), frequency: unit($0.frequency))
    }
    return point
  }

  /// The points up to the trim, with one added there when later points existed.
  private static func cut<P>(
    _ points: [P], at trimAt: Double, time: (P) -> Double, added: () -> P
  ) -> [P] {
    var kept = Array(points.prefix { time($0) <= trimAt })
    let endsThere = kept.last.map { time($0) >= trimAt } ?? false
    if kept.count < points.count, !endsThere {
      kept.append(added())
    }
    return kept
  }
}

nonisolated extension Haptic {
  /// The points of a shape as a clip again, each emphasis on the point at its time.
  init(_ shape: Shape) {
    let points = shape.amplitude
    var amplitude = points.map { Amplitude(time: $0.ms / 1000, amplitude: $0.value) }
    // Both lists are in the order of time.
    var index = 0
    for (number, tap) in shape.emphasis.enumerated() {
      while index < points.count, points[index].ms < tap.ms { index += 1 }
      // On a step, the strongest point that is not stronger than the emphasis, because the SDK
      // refuses a stronger one. Where a second emphasis follows, it needs the later point.
      let isLast = shape.emphasis.dropFirst(number + 1).first?.ms != tap.ms
      while index + 1 < points.count, points[index + 1].ms == tap.ms {
        let (this, next) = (points[index].value, points[index + 1].value)
        let isNextBetter = isLast && this < next && next <= tap.amplitude
        guard this > tap.amplitude || isNextBetter else { break }
        index += 1
      }
      guard index < points.count, points[index].ms == tap.ms else { continue }
      amplitude[index].emphasis = Emphasis(
        amplitude: max(tap.amplitude, points[index].value), frequency: tap.frequency)
      index += 1
    }
    let frequency = shape.frequency.map { Frequency(time: $0.ms / 1000, frequency: $0.value) }
    self.init(
      version: Version(major: 1, minor: 0, patch: 0),
      signals: Signals(
        continuous: Continuous(
          envelopes: Envelopes(
            amplitude: amplitude, frequency: frequency.isEmpty ? nil : frequency))))
  }
}

nonisolated extension [Shape.Point] {
  /// On the line between the neighbouring points; at a step the later value; 0 without points.
  /// The times may be in any unit, `time` in the same.
  func value(at time: Double) -> Double {
    guard let index = lastIndex(where: { $0.ms <= time }) else { return first?.value ?? 0 }
    let from = self[index]
    guard index < count - 1 else { return from.value }
    let to = self[index + 1]
    return from.value + (to.value - from.value) * (time - from.ms) / (to.ms - from.ms)
  }
}
