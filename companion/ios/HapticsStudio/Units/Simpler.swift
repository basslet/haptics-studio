/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// A frequency range in percent, written `[low, high]`.
nonisolated struct FrequencyRange: Codable, Equatable, Sendable {
  var low: Double
  var high: Double

  init(_ low: Double, _ high: Double) {
    self.low = low
    self.high = high
  }

  init(from decoder: any Decoder) throws {
    var values = try decoder.unkeyedContainer()
    low = try values.decode(Double.self)
    high = try values.decode(Double.self)
  }

  func encode(to encoder: any Encoder) throws {
    var values = encoder.unkeyedContainer()
    try values.encode(low)
    try values.encode(high)
  }
}

/// What a simpler phone can do.
nonisolated struct Settings: Codable, Equatable, Sendable {
  enum Method: String, Codable, Sendable { case envelope, waveform, onoff }
  /// `nil` where there is no choice.
  var method: Method?
  var fixedStrength = false
  var fixedFrequency = false
  var emphasis = true
  var range = FrequencyRange(0, 100)
}

/// A vibration with amplitudes 0 to 255 and timings in ms.
nonisolated struct Waveform: Codable, Equatable, Sendable {
  var amplitudes: [Int]
  var timings: [Int]
}

/// Takes from a clip what a simpler phone would not play.
nonisolated enum Simpler {
  enum Phone: String, CaseIterable, Sendable {
    case midRange = "mid-range"
    case budget, old
  }
  /// What the app plays.
  enum Column: String, Sendable { case ahap, waveform }
  enum End: String, Sendable { case low, high }

  /// Settings after the vibration method has locked some of them, with values 0 to 1.
  struct Rules {
    let fixedStrength: Bool
    let fixedFrequency: Bool
    let emphasis: Bool
    private let low: Double
    private let high: Double

    init(_ settings: Settings) {
      let method = settings.method
      fixedStrength = settings.fixedStrength || method == .onoff
      fixedFrequency = settings.fixedFrequency || method == .waveform || method == .onoff
      emphasis = settings.emphasis && method != .envelope
      low = settings.range.low / 100
      high = settings.range.high / 100
    }

    /// A narrower range squeezes: 0 and 1 become its ends.
    func tune(_ frequency: Double) -> Double {
      fixedFrequency ? (low + high) / 2 : low + (high - low) * frequency
    }
  }

  static func preset(_ phone: Phone, for column: Column) -> Settings {
    let choice = column == .waveform
    switch phone {
    case .midRange:
      return Settings(method: choice ? .envelope : nil, range: FrequencyRange(25, 75))
    case .budget:
      return Settings(
        method: choice ? .waveform : nil, fixedFrequency: !choice, emphasis: false)
    case .old:
      return Settings(
        method: choice ? .onoff : nil, fixedStrength: !choice, fixedFrequency: !choice,
        emphasis: false)
    }
  }

  /// The range with one end moved; the ends stay apart and do not cross.
  static func move(_ range: FrequencyRange, _ end: End, to percent: Double) -> FrequencyRange {
    let gap = Constants.minRangeWidthPercent
    return switch end {
    case .low: FrequencyRange(min(max(percent, 0), range.high - gap), range.high)
    case .high: FrequencyRange(range.low, max(min(percent, 100), range.low + gap))
    }
  }

  static func apply(_ settings: Settings, to shape: Shape) -> Shape {
    let rules = Rules(settings)
    var result = shape
    if rules.fixedStrength { result.amplitude = full(result.amplitude) }
    let silent = rules.tune(0)
    if shape.frequency.isEmpty, shape.lengthMs > 0, silent != 0 {
      result.frequency = [0, Double(shape.lengthMs)].map { Shape.Point(ms: $0, value: silent) }
    } else {
      result.frequency = shape.frequency.map {
        Shape.Point(ms: $0.ms, value: rules.tune($0.value))
      }
    }
    result.emphasis = (rules.emphasis ? shape.emphasis : [])
      .filter { !rules.fixedStrength || $0.amplitude >= Constants.fullStrengthFrom }
      .map {
        Shape.Emphasis(
          ms: $0.ms, amplitude: rules.fixedStrength ? 1 : $0.amplitude,
          frequency: rules.tune($0.frequency))
      }
    return result
  }

  /// A waveform has strength only; emphasis is mixed in, so the caller takes the one without.
  static func apply(_ settings: Settings, to waveform: Waveform) -> Waveform {
    guard Rules(settings).fixedStrength else { return waveform }
    var result = waveform
    result.amplitudes = waveform.amplitudes.map {
      Double($0) / 255 >= Constants.fullStrengthFrom ? 255 : 0
    }
    return result
  }

  /// "Full or nothing", with a step added where the line between two points reaches the threshold.
  /// It leaves no two equal points in a row.
  static func full(_ points: [Shape.Point]) -> [Shape.Point] {
    let at = Constants.fullStrengthFrom
    let step = { (value: Double) -> Double in value >= at ? 1 : 0 }
    var out: [Shape.Point] = []
    func push(_ ms: Double, _ value: Double) {
      if let last = out.last, abs(last.ms - ms) < 1e-9, last.value == value { return }
      out.append(Shape.Point(ms: ms, value: value))
    }
    for (index, from) in points.enumerated() {
      push(from.ms, step(from.value))
      guard index < points.count - 1 else { break }
      let to = points[index + 1]
      guard step(from.value) != step(to.value) else { continue }
      var crossing = from.ms + (at - from.value) / (to.value - from.value) * (to.ms - from.ms)
      // A point keeps its own time to the last digit, because its emphasis is found by it.
      if abs(to.ms - crossing) < 1e-9 { crossing = to.ms }
      push(crossing, step(from.value))
      push(crossing, step(to.value))
    }
    return out
  }
}
