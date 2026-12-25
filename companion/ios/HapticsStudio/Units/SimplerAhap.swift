/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// A rendered clip for Core Haptics: two AHAP patterns.
nonisolated struct Ahap: Codable, Equatable, Sendable {
  var continuous: Pattern
  var transients: Pattern?

  struct Pattern: Codable, Equatable, Sendable {
    var items: [Item]
    var version: Double

    enum CodingKeys: String, CodingKey {
      case items = "Pattern"
      case version = "Version"
    }
  }

  /// A curve or an event.
  struct Item: Codable, Equatable, Sendable {
    var curve: Curve?
    var event: Event?

    enum CodingKeys: String, CodingKey {
      case curve = "ParameterCurve"
      case event = "Event"
    }
  }

  struct Curve: Codable, Equatable, Sendable {
    var points: [ControlPoint]
    var id: String
    var time: Double

    enum CodingKeys: String, CodingKey {
      case points = "ParameterCurveControlPoints"
      case id = "ParameterID"
      case time = "Time"
    }
  }

  struct ControlPoint: Codable, Equatable, Sendable {
    var value: Double
    var time: Double

    enum CodingKeys: String, CodingKey {
      case value = "ParameterValue"
      case time = "Time"
    }
  }

  struct Event: Codable, Equatable, Sendable {
    var duration: Double?
    var parameters: [Parameter]
    var type: String
    var time: Double

    enum CodingKeys: String, CodingKey {
      case duration = "EventDuration"
      case parameters = "EventParameters"
      case type = "EventType"
      case time = "Time"
    }
  }

  struct Parameter: Codable, Equatable, Sendable {
    var id: String
    var value: Double

    enum CodingKeys: String, CodingKey {
      case id = "ParameterID"
      case value = "ParameterValue"
    }
  }
}

/// The values of both curves and the strength of a tap are square roots, the sharpness of a
/// tap is not. A root is compared by its square, so a range means the same on both platforms.
nonisolated extension Simpler {
  private static let intensityCurve = "HapticIntensityControl"
  private static let sharpnessCurve = "HapticSharpnessControl"

  static func apply(_ settings: Settings, to ahap: Ahap) -> Ahap {
    let rules = Rules(settings)
    var result = ahap
    result.continuous.items = continuous(ahap.continuous.items, rules)
    result.transients = nil
    if rules.emphasis, var transients = ahap.transients {
      transients.items = transients.items.compactMap { tap($0, rules) }
      result.transients = transients.items.isEmpty ? nil : transients
    }
    return result
  }

  private static func continuous(_ items: [Ahap.Item], _ rules: Rules) -> [Ahap.Item] {
    var out = items
    func index(_ id: String) -> Int? { out.firstIndex { $0.curve?.id == id } }
    let intensity = index(intensityCurve)
    if rules.fixedStrength, let intensity {
      change(&out[intensity]) { full($0, at: Constants.fullStrengthFrom.squareRoot()) }
    }
    let middle = rules.middle.squareRoot()
    let (low, high) = (rules.low.squareRoot(), rules.high.squareRoot())
    if let sharpness = index(sharpnessCurve) {
      change(&out[sharpness]) { points in
        rules.fixedFrequency
          ? points.map { Shape.Point(ms: $0.ms, value: middle) } : clamp(points, low, high)
      }
    } else if let intensity, let points = out[intensity].curve?.points,
      let first = points.first?.time, let last = points.last?.time
    {
      let value = rules.fixedFrequency ? middle : min(high, max(low, 0))
      if value != 0 {
        let curve = Ahap.Curve(
          points: [first, last].map { Ahap.ControlPoint(value: value, time: $0) },
          id: sharpnessCurve, time: first)
        out.insert(Ahap.Item(curve: curve), at: intensity + 1)
      }
    }
    return out
  }

  /// Runs the rules of a shape's lines over the control points of a curve.
  private static func change(_ item: inout Ahap.Item, _ rule: ([Shape.Point]) -> [Shape.Point]) {
    guard let points = item.curve?.points else { return }
    item.curve?.points = rule(points.map { Shape.Point(ms: $0.time, value: $0.value) })
      .map { Ahap.ControlPoint(value: $0.value, time: $0.ms) }
  }

  /// A transient, or `nil` when full or nothing leaves nothing of it.
  private static func tap(_ item: Ahap.Item, _ rules: Rules) -> Ahap.Item? {
    guard var event = item.event else { return item }
    for index in event.parameters.indices {
      let value = event.parameters[index].value
      switch event.parameters[index].id {
      case "HapticIntensity" where rules.fixedStrength:
        if value * value < Constants.fullStrengthFrom { return nil }
        event.parameters[index].value = 1
      case "HapticSharpness":
        event.parameters[index].value =
          rules.fixedFrequency ? rules.middle : min(rules.high, max(rules.low, value))
      default:
        break
      }
    }
    return Ahap.Item(event: event)
  }
}
