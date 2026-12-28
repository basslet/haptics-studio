// SPDX-License-Identifier: MIT

import Foundation
import Testing

@testable import HapticsStudio

/// What the Haptics SDK makes of the app's clips.
struct AhapTests {
  /// Every shared clip against the desktop's rendering of it.
  @Test func everyClipIsRenderedAsOnTheDesktop() throws {
    let library = try ClipLibrary()
    let clips = library.demos + library.lessons
    var rendered: [String] = []
    try Expected.check("Ahap", inputs: ["clip"]) { object in
      let id: String = try Expected.value(object, "clip")
      rendered.append(id)
      let clip = try #require(clips.first { $0.id == id })
      let ahap = try #require(clip.shape.ahap())
      // The expected values are rounded to a millionth, closer than the cases ask for.
      #expect(largestDifference(ahap, object["ahap"] as Any) < 0.000_002, "\(id)")
      // `Player` takes a clip to be as long as its shape says, to the millisecond.
      #expect(ends(ahap).map { Int(($0 * 1000).rounded()) } == [clip.shape.lengthMs], "\(id)")
      return ["ahap": ahap]
    }
    #expect(rendered.sorted() == clips.map(\.id).sorted())
  }

  private func largestDifference(_ one: Any, _ other: Any) -> Double {
    switch (one, other) {
    case (let a as [String: Any], let b as [String: Any]):
      a.keys.map { largestDifference(a[$0]!, b[$0] ?? NSNull()) }.max() ?? 0
    case (let a as [Any], let b as [Any]):
      zip(a, b).map(largestDifference).max() ?? 0
    case (let a as Double, let b as Double): abs(a - b)
    default: 0
    }
  }

  private func shape(_ json: String, trimAt: Double? = nil) throws -> Shape {
    let text = #"{"signals":{"continuous":{"envelopes":{\#(json)}}}}"#
    let haptic = try JSONDecoder().decode(Haptic.self, from: Data(text.utf8))
    return Shape(haptic: haptic, trimAt: trimAt)
  }

  private let tapped = #"""
    "amplitude":[{"time":0,"amplitude":0.2},
      {"time":0.5,"amplitude":0.4,"emphasis":{"amplitude":0.9,"frequency":0.3}},
      {"time":0.5,"amplitude":0.1},
      {"time":1,"amplitude":0.6,"emphasis":{"amplitude":0.7,"frequency":1}}],
    "frequency":[{"time":0,"frequency":0},{"time":1,"frequency":1}]
    """#

  @Test func aShapeIsWrittenBackAsItsClip() throws {
    let shape = try shape(tapped)
    let haptic = Haptic(shape)
    #expect(Shape(haptic: haptic, trimAt: nil) == shape)
    let points = haptic.signals.continuous.envelopes.amplitude ?? []
    // On a step, the emphasis stays with the first of the two points.
    #expect(points.map { $0.emphasis?.amplitude } == [nil, 0.9, nil, 0.7])
  }

  @Test func aTrimmedClipEndsAtItsTrimWithTheTapsBeforeIt() throws {
    let ahap = try #require(try shape(tapped, trimAt: 0.75).ahap())
    #expect(taps(ahap) == [0.5])
    #expect(ends(ahap) == [0.75])
  }

  private func events(_ ahap: [String: Any], _ part: String) -> [[String: Any]] {
    let pattern = (ahap[part] as? [String: Any])?["Pattern"] as? [[String: Any]] ?? []
    return pattern.compactMap { $0["Event"] as? [String: Any] }
  }

  private func taps(_ ahap: [String: Any]) -> [Double] {
    events(ahap, "transients").compactMap { $0["Time"] as? Double }
  }

  private func ends(_ ahap: [String: Any]) -> [Double] {
    events(ahap, "continuous").map { ($0["Time"] as! Double) + ($0["EventDuration"] as! Double) }
  }

  @Test func aSimplerPhoneIsRenderedFromItsOwnPoints() throws {
    let designed = try shape(tapped)
    for phone in Simpler.Phone.allCases {
      let simpler = Simpler.apply(Simpler.preset(phone, for: .ahap), to: designed)
      let ahap = try #require(simpler.ahap(), "\(phone)")
      #expect(taps(ahap) == (phone == .midRange ? [0.5, 1] : []), "\(phone)")
    }
  }

  @Test func anEmphasisWeakerThanItsPointIsRaisedToIt() throws {
    let weak = try shape(
      #""amplitude":[{"time":0,"amplitude":0.8,"emphasis":{"amplitude":0.3,"frequency":0}},{"time":1,"amplitude":0}]"#
    )
    #expect(taps(try #require(weak.ahap())) == [0])
  }

  @Test func onAStepAnEmphasisGoesToThePointThatIsNotStronger() throws {
    let step = try shape(
      #""amplitude":[{"time":0,"amplitude":0.9},{"time":0.5,"amplitude":0.9},{"time":0.5,"amplitude":0.1,"emphasis":{"amplitude":0.2,"frequency":0}},{"time":1,"amplitude":0}]"#
    )
    let points = Haptic(step).signals.continuous.envelopes.amplitude ?? []
    #expect(points.map { $0.emphasis?.amplitude } == [nil, nil, 0.2, nil])
  }

  @Test func onARisingStepAnEmphasisGoesToTheStrongerPoint() throws {
    let rising = { (first: String, second: String) in
      try shape(
        """
        "amplitude":[{"time":0,"amplitude":0.1},{"time":0.5,"amplitude":0.1\(first)},
          {"time":0.5,"amplitude":0.8\(second)},{"time":1,"amplitude":0}]
        """)
    }
    let tap = { (strength: Double) in #","emphasis":{"amplitude":\#(strength),"frequency":0}"# }
    let taps = { (shape: Shape) in
      Haptic(shape).signals.continuous.envelopes.amplitude?.map { $0.emphasis?.amplitude }
    }
    #expect(taps(try rising("", tap(0.9))) == [nil, nil, 0.9, nil])
    // One that is too weak for the second point belongs to the first.
    #expect(taps(try rising(tap(0.4), "")) == [nil, 0.4, nil, nil])
    #expect(taps(try rising(tap(0.85), tap(0.9))) == [nil, 0.85, 0.9, nil])
  }

  @Test func anEmphasisWithoutAPointLeavesTheOthers() {
    let point = { (ms: Double) in Shape.Point(ms: ms, value: 0) }
    let tap = { (ms: Double) in Shape.Emphasis(ms: ms, amplitude: 1, frequency: 0) }
    let shape = Shape(
      lengthMs: 3, amplitude: [0, 1, 3].map(point), frequency: [], emphasis: [1, 2, 3].map(tap))
    let points = Haptic(shape).signals.continuous.envelopes.amplitude ?? []
    #expect(points.map { $0.emphasis != nil } == [false, true, true])
  }

  /// "Full or nothing" adds a step where a line reaches 2 %, also where a point sits right there.
  @Test func fullOrNothingKeepsEveryTapOnAPointOfTwoPercent() {
    var settings = Settings()
    settings.fixedStrength = true
    var lost = 0
    for index in 1...4000 {
      let from = Double(index) * 0.137
      let at = from + Double(index % 97) * 0.731 + 0.3
      let points = [(0.0, 0.0), (from, 0.001 * Double(index % 19)), (at, 0.02), (at + 50, 0.5)]
      let shape = Shape(
        lengthMs: Int(at + 50), amplitude: points.map { Shape.Point(ms: $0.0, value: $0.1) },
        frequency: [], emphasis: [.init(ms: at, amplitude: 0.5, frequency: 0)])
      let simpler = Haptic(Simpler.apply(settings, to: shape)).signals.continuous.envelopes
      lost += simpler.amplitude?.contains { $0.emphasis != nil } == true ? 0 : 1
    }
    #expect(lost == 0)
  }

  @Test func anEmptyClipIsNotRendered() {
    #expect(Shape(lengthMs: 0, amplitude: [], frequency: [], emphasis: []).ahap() == nil)
  }
}
