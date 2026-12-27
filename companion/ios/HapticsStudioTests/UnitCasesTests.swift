/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

/// One test per file of `companion/shared/expected/`.
struct UnitCasesTests {
  @Test func shape() throws {
    try Expected.check("Shape", inputs: ["haptic"], optional: ["trimAt"]) { object in
      var input: [String: Any] = try Expected.value(object, "haptic")
      // The version of the clip format, which the app does not read.
      input["version"] = nil
      let haptic = try Expected.decode(input, as: Haptic.self)
      let trimAt: Double? = object["trimAt"] == nil ? nil : try Expected.value(object, "trimAt")
      return ["shape": json(Shape(haptic: haptic, trimAt: trimAt))]
    }
  }

  /// JSON cannot write these, so they have no shared case.
  @Test(arguments: [Double.nan, .infinity])
  func aTimeThatIsNoNumberMakesTheClipEmpty(_ time: Double) {
    let points = [0, time].map { Haptic.Amplitude(time: $0, amplitude: 0.5) }
    let envelopes = Haptic.Envelopes(amplitude: points)
    let haptic = Haptic(signals: .init(continuous: .init(envelopes: envelopes)))
    #expect(Shape(haptic: haptic, trimAt: nil).lengthMs == 0)
  }

  @Test func ring() throws {
    try Expected.check("Ring", inputs: ["shape", "mode", "elapsedMs"]) { object in
      let ring = Ring(
        shape: try readShape(object, "shape"), mode: try Expected.raw(object, "mode"))
      let lit = ring.lit(elapsedMs: try Expected.optionalDouble(object, "elapsedMs"))
      return [
        "bars": zip(ring.bars, lit).map { bar, lit -> Any in
          guard let bar else { return NSNull() }
          return [bar.height, bar.hue, lit] as [Any]
        },
        "dots": ring.dots.map { [$0.bar, $0.strength] as [Any] },
        "strokes": Dictionary(uniqueKeysWithValues: [1, 2].map { ("\($0)", strokes(ring, $0)) }),
      ]
    }
  }

  private func strokes(_ ring: Ring, _ group: Int) -> [Any] {
    stride(from: 0, to: ring.bars.count, by: group).map { from -> Any in
      guard let bar = ring.stroke(from: from, group: group) else { return NSNull() }
      return [bar.height, bar.hue] as [Any]
    }
  }

  @Test func dial() throws {
    try Expected.check("Dial", inputs: ["gripDeg", "turned"]) { object in
      let dial = Dial(
        gripDeg: try Expected.value(object, "gripDeg"),
        turned: try Expected.value(object, "turned"))
      return ["grip": dial.grip, "steps": dial.steps, "arrows": dial.arrows]
    }
  }

  @Test func playLogic() throws {
    try Expected.check(
      "PlayLogic", inputs: ["mode", "lengthMs", "events"], optional: ["gripDeg"]
    ) { object in
      var logic = PlayLogic(
        mode: try Expected.raw(object, "mode"), lengthMs: try Expected.value(object, "lengthMs"),
        gripDeg: object["gripDeg"] == nil ? 0 : try Expected.value(object, "gripDeg"))
      var commands: [[Any]] = []
      for entry in try Expected.value(object, "events", as: [[Any]].self) {
        let (event, atMs) = try event(entry)
        if let command = logic.on(event, atMs: atMs) {
          commands.append([command.rawValue, atMs])
        }
      }
      return ["commands": commands]
    }
  }

  @Test func length() throws {
    try Expected.check("Length", inputs: ["lengthMs", "elapsedMs"]) { object in
      let lengthMs: Int = try Expected.value(object, "lengthMs")
      let elapsedMs = try Expected.optionalDouble(object, "elapsedMs")
      return [
        "text": String(localized: Length.text(lengthMs: lengthMs, elapsedMs: elapsedMs)),
        "listText": String(localized: Length.listText(lengthMs: lengthMs)),
      ]
    }
  }

  @Test func age() throws {
    try Expected.check("Age", inputs: ["seconds"]) { object in
      let seconds: Int = try Expected.value(object, "seconds")
      return [
        "text": String(localized: Age.text(seconds: seconds)),
        "spoken": String(localized: Age.spoken(seconds: seconds)),
      ]
    }
  }

  private func event(_ entry: [Any]) throws -> (PlayLogic.Event, Double) {
    let malformed = Expected.Malformed(what: "event \(entry)")
    guard let name = entry.first as? String else { throw malformed }
    let numbers = entry.dropFirst().compactMap { ($0 as? NSNumber)?.doubleValue }
    guard numbers.count == entry.count - 1, let atMs = numbers.first else { throw malformed }
    let rest = Array(numbers.dropFirst())
    let finger = rest.first.map { Int($0) } ?? 1
    switch (name, rest.count) {
    case ("press", 0...1): return (.press(finger: finger), atMs)
    case ("release", 0...1): return (.release(finger: finger), atMs)
    case ("cancel", 0...1): return (.cancel(finger: finger), atMs)
    case ("turn", 1...2):
      return (.turn(degrees: rest[0], finger: rest.count > 1 ? Int(rest[1]) : 1), atMs)
    case ("activate", 0): return (.activate, atMs)
    case ("leave", 0): return (.leave, atMs)
    case ("ended", 0): return (.ended, atMs)
    default: throw malformed
    }
  }
}

/// A shape as `expected/` writes it.
func json(_ shape: Shape) -> [String: Any] {
  [
    "lengthMs": shape.lengthMs,
    "amplitude": shape.amplitude.map { [$0.ms, $0.value] },
    "frequency": shape.frequency.map { [$0.ms, $0.value] },
    "emphasis": shape.emphasis.map { [$0.ms, $0.amplitude, $0.frequency] },
  ]
}

/// The shape under `key`, failing on anything it would drop.
func readShape(_ object: Expected.Object, _ key: String) throws -> Shape {
  let input: Expected.Object = try Expected.value(object, key)
  func rows(_ name: String, _ width: Int) throws -> [[Double]] {
    let rows: [[Double]] = try Expected.value(input, name)
    guard rows.allSatisfy({ $0.count == width }) else {
      throw Expected.Malformed(what: "\(name) rows are not \(width) wide")
    }
    return rows
  }
  let shape = Shape(
    lengthMs: try Expected.value(input, "lengthMs"),
    amplitude: try rows("amplitude", 2).map { Shape.Point(ms: $0[0], value: $0[1]) },
    frequency: try rows("frequency", 2).map { Shape.Point(ms: $0[0], value: $0[1]) },
    emphasis: try rows("emphasis", 3).map {
      Shape.Emphasis(ms: $0[0], amplitude: $0[1], frequency: $0[2])
    })
  if let difference = Expected.difference(json(shape), input, at: key) {
    throw Expected.Malformed(what: difference)
  }
  return shape
}
