/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import XCTest

/// Frames on the screen: everything is inside it, apart from the rest, and large enough to
/// touch. Also with the system's accessibility audit.
final class LayoutTests: AppTestCase {
  private func check(_ state: String, scrolls: Bool = false) {
    let window = app.windows.firstMatch.frame
    var frames: [(name: String, frame: CGRect, touch: Bool)] = []
    for (query, touch) in [(app.buttons, true), (app.switches, true), (app.staticTexts, false)] {
      for element in query.allElementsBoundByIndex
      where element.isHittable && element.label != "Sheet Grabber" {
        // The tab bar is the system's: at the bottom, over what scrolls, or on a wide phone a
        // narrow one at the side.
        if app.tabBars.firstMatch.exists, app.tabBars.firstMatch.frame.contains(element.frame) {
          continue
        }
        if ["Play", "Learn", "Settings"].contains(element.label), element.frame.width < 48,
          element.frame.minX > window.width * 0.8
        {
          continue
        }
        frames.append((element.label, element.frame, touch))
      }
    }
    XCTAssertGreaterThan(frames.count, 3, state)
    for (name, frame, touch) in frames {
      XCTAssert(
        frame.minX >= window.minX - 0.5 && frame.maxX <= window.maxX + 0.5,
        "\(state): \(name) \(frame) leaves the screen")
      if !scrolls {
        XCTAssertLessThanOrEqual(frame.maxY, window.maxY, "\(state): \(name)")
      }
      if touch {
        XCTAssert(
          frame.width >= 47.5 && frame.height >= 47.5, "\(state): \(name) is \(frame.size)")
      }
      XCTAssertFalse(name.isEmpty, "\(state): a control without a name at \(frame)")
    }
    for (index, one) in frames.enumerated() {
      for other in frames.dropFirst(index + 1) {
        // A text inside a control is that control's.
        if one.frame.insetBy(dx: -1, dy: -1).contains(other.frame)
          || other.frame.insetBy(dx: -1, dy: -1).contains(one.frame)
        {
          continue
        }
        let both = one.frame.intersection(other.frame)
        XCTAssert(
          both.isNull || both.width < 1 || both.height < 1,
          "\(state): \(one.name) \(one.frame) overlaps \(other.name) \(other.frame)")
      }
    }
  }

  private static let states: [(String, [String: String])] = [
    ("play", ["clip": "mallet"]),
    ("playing long", ["clip": "engine", "elapsedMs": "12400"]),
    ("no haptics", ["clip": "gear", "noHaptics": "YES"]),
    ("scroll", ["clip": "switch", "mode": "scroll"]),
  ]

  private func everyState(largest: Bool) {
    for (name, arguments) in Self.states {
      launch(arguments, largest: largest)
      check(name, scrolls: largest)
    }
    launch(["clip": "rowing"], simpler: "budget", largest: largest)
    element("simpler").tap()
    XCTAssert(element("play.simpler").waitForExistence(timeout: 10))
    check("simpler", scrolls: true)
    launch(["clip": "kick"], largest: largest)
    element("clipName").tap()
    XCTAssert(element("row.kick").waitForExistence(timeout: 10))
    check("clips", scrolls: true)
  }

  func testFrames() { everyState(largest: false) }

  func testFramesWithTheLargestText() { everyState(largest: true) }

  func testAccessibilityAudit() throws {
    for (_, arguments) in Self.states {
      launch(arguments)
      try audit()
    }
    launch(["clip": "rowing"], simpler: "budget")
    element("simpler").tap()
    XCTAssert(element("play.simpler").waitForExistence(timeout: 10))
    try audit()
  }

  /// Without the audit's guess at Dynamic Type, which names every text in a font of the app's
  /// own; `testTextFollowsTheSystemsSize` measures that instead. Without its contrast finding
  /// about the system's switch in the design's colour.
  private func audit() throws {
    try app.performAccessibilityAudit(for: .all.subtracting(.dynamicType)) { issue in
      let what = issue.element?.debugDescription.prefix(300) ?? "-"
      print("AUDIT \(issue.compactDescription): \(what)")
      // These two lines shrink or break by words to stay whole, which the pictures show at
      // every size and the audit's guess does not see.
      let whole = ["the ring around", "Simulate a simpler phone"]
      return issue.auditType == .contrast && issue.element?.elementType == .switch
        || issue.auditType == .textClipped && whole.contains(issue.element?.label ?? "")
    }
  }

  func testTextFollowsTheSystemsSize() {
    func heights(largest: Bool) -> [CGFloat] {
      launch(["clip": "mallet"], largest: largest)
      return ["Demos", "Mallet", "2.5 s"].map { app.staticTexts[$0].firstMatch.frame.height }
    }
    for (small, large) in zip(heights(largest: false), heights(largest: true)) {
      XCTAssertGreaterThan(large, small * 1.3)
    }
  }

  func testEveryModeKeepsTheRestInPlace() {
    launch(["clip": "mallet"])
    let button = play.frame
    let modes = app.buttons["Loop"].frame
    for mode in ["Hold", "Loop"] {
      app.buttons[mode].tap()
      XCTAssertEqual(play.frame, button, "the play button stays in place in \(mode)")
      XCTAssertEqual(app.buttons["Loop"].frame, modes, mode)
    }
  }
}
