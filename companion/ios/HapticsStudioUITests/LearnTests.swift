/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import XCTest

/// Learn, Settings and This phone with the real shell: their pictures, the ways back, who stops
/// a clip and where things are.
final class LearnTests: AppTestCase {
  private func open(
    _ tab: String, _ arguments: [String: String] = [:], largest: Bool = false,
    shows ready: String
  ) {
    launch(arguments, largest: largest)
    app.buttons[tab].firstMatch.tap()
    wait(element(ready), ready)
  }

  /// Taps until `shows` is there.
  private func tap(_ id: String, shows ready: String, line: UInt = #line) {
    element(id).tap()
    wait(element(ready), ready, line: line)
  }

  private func next(shows ready: String) {
    app.buttons["Next"].tap()
    wait(element(ready), ready)
  }

  private var basics: [String] {
    ["lesson.kick", "lesson.strong", "lesson.constant", "lesson.low", "lesson.three_clicks"]
  }

  private var tips: [String] { ["lesson.button", "lesson.snow", "lesson.box", "lesson.oar"] }

  /// Every screen behind Learn, with the mockup's name.
  private func walkLearn(_ look: (String) -> Void) {
    look("Learn")
    for (card, number, steps) in [("learn.basics", 1, basics), ("learn.tips", 2, tips)] {
      tap(card, shows: steps[0])
      for (index, id) in steps.enumerated() {
        if index > 0 { next(shows: id) }
        look("Learn-\(number)\(["a", "b", "c", "d", "e"][index])")
      }
      app.buttons["Done"].tap()
      wait(element("learn.own"))
    }
    element("learn.own").tap()
    wait(app.buttons["Open the download page"])
    look("Learn-3")
  }

  func testPicturesOfLearn() {
    open("Learn", shows: "learn.basics")
    walkLearn(save)
  }

  func testPicturesOfSettingsAndThisPhone() {
    open("Settings", shows: "thisPhone")
    save("Settings")
    tap("thisPhone", shows: "lesson.three_clicks")
    save("Phone-iOS")
    open("Settings", ["desktop": "paired"], shows: "thisPhone")
    save("Settings-Paired")
  }

  private func check(_ state: String, scrolls: Bool) {
    let window = app.windows.firstMatch.frame
    for element in app.buttons.allElementsBoundByIndex where element.isHittable {
      let frame = element.frame
      // The tab bar is the system's.
      if app.tabBars.firstMatch.exists, app.tabBars.firstMatch.frame.contains(frame) { continue }
      XCTAssert(
        frame.minX >= window.minX - 0.5 && frame.maxX <= window.maxX + 0.5,
        "\(state): \(element.label) \(frame) leaves the screen")
      if !scrolls { XCTAssertLessThanOrEqual(frame.maxY, window.maxY, "\(state)") }
      XCTAssert(
        frame.width >= 47.5 && frame.height >= 47.5, "\(state): \(element.label) is \(frame.size)")
    }
  }

  func testFramesWithTheLargestText() {
    open("Learn", largest: true, shows: "learn.basics")
    element("learn.basics").tap()
    for index in basics.indices {
      wait(app.buttons[index == basics.count - 1 ? "Done" : "Next"])
      check("step \(index)", scrolls: true)
      save("LargeText-Learn-1\(index)")
      // The button is below what the screen holds.
      let button = app.buttons[index == basics.count - 1 ? "Done" : "Next"]
      for _ in 0..<6 where !button.isHittable { app.swipeUp() }
      button.tap()
    }
    wait(element("learn.own"))
    open("Settings", largest: true, shows: "thisPhone")
    check("settings", scrolls: true)
    save("LargeText-Settings")
    tap("thisPhone", shows: "lesson.three_clicks")
    check("this phone", scrolls: true)
    save("LargeText-Phone")
  }

  func testAccessibilityAudit() throws {
    open("Learn", shows: "learn.basics")
    try audit()
    tap("learn.basics", shows: "lesson.kick")
    try audit()
    next(shows: "lesson.strong")
    try audit()
    open("Settings", shows: "thisPhone")
    try audit()
    tap("thisPhone", shows: "lesson.three_clicks")
    try audit()
  }

  /// `height` is a part of the screen's: a drag over a button that is not taken back is a tap.
  private func swipeBack(at height: CGFloat = 0.6) {
    let edge = app.windows.firstMatch.coordinate(
      withNormalizedOffset: CGVector(dx: 0, dy: height))
    edge.press(forDuration: 0.05, thenDragTo: edge.withOffset(CGVector(dx: 320, dy: 0)))
  }

  func testTheWaysBack() {
    open("Learn", shows: "learn.basics")
    tap("learn.basics", shows: "lesson.kick")
    next(shows: "lesson.strong")
    swipeBack()
    wait(element("lesson.kick"), "a swipe from the edge goes back a step")
    swipeBack()
    wait(element("learn.basics"), "and from the first step to Learn")
    // A swipe where there is no way back leaves the screen usable: below the cards.
    swipeBack(at: 0.84)
    tap("learn.tips", shows: "lesson.button")
    app.buttons["Learn"].firstMatch.tap()
    wait(element("learn.tips"))
    app.buttons["Settings"].firstMatch.tap()
    tap("thisPhone", shows: "lesson.three_clicks")
    swipeBack()
    wait(element("thisPhone"))
  }

  /// The step below shows during the swipe, and must not take the step's clips with it.
  func testASwipeBackThatIsNotFinishedLeavesTheStepAsItWas() {
    open("Learn", shows: "learn.basics")
    tap("learn.basics", shows: "lesson.kick")
    next(shows: "lesson.strong")
    let strong = element("lesson.strong")
    let length = strong.value as? String
    let edge = app.windows.firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.6))
    edge.press(
      forDuration: 0.05, thenDragTo: edge.withOffset(CGVector(dx: 70, dy: 0)),
      withVelocity: .slow, thenHoldForDuration: 0.5)
    wait(strong)
    XCTAssertEqual(strong.value as? String, length)
    strong.tap()
    XCTAssertEqual(strong.label, "Stop, Strong")
  }

  func testAnotherStepAndTheBackgroundStopALesson() {
    open("Learn", shows: "learn.tips")
    tap("learn.tips", shows: "lesson.button")
    for id in tips.dropFirst() { next(shows: id) }
    let oar = element("lesson.oar")
    func start() {
      XCTAssertEqual(oar.label, "Play, Oar")
      oar.tap()
      XCTAssertEqual(oar.label, "Stop, Oar")
    }
    XCTAssertFalse(app.tabBars.firstMatch.exists, "a step has no tab bar")
    start()
    app.buttons["Back"].tap()
    next(shows: "lesson.oar")
    start()
    XCUIApplication(bundleIdentifier: "com.apple.Preferences").activate()
    XCTAssert(app.wait(for: .runningBackground, timeout: 10))
    app.activate()
    wait(oar)
    XCTAssertEqual(oar.label, "Play, Oar")
  }

  /// Without a test's motor: what an iPad and a simulator report.
  func testADeviceWithoutHapticsSaysSoOnThisPhone() {
    app = XCUIApplication()
    app.launchArguments = ["-welcomed", "YES"]
    app.launch()
    app.buttons["Settings"].firstMatch.tap()
    wait(element("thisPhone"))
    element("thisPhone").tap()
    wait(app.staticTexts["This device has no haptics."])
    XCTAssertFalse(app.staticTexts["Sound inside haptics"].exists)
    XCTAssertFalse(element("lesson.three_clicks").exists, "no button that does nothing")
    save("Phone-NoHaptics")
  }

  func testTheFirstScreenCanBeSeenAgain() {
    open("Settings", shows: "thisPhone")
    app.buttons["Show the first screen again"].tap()
    wait(app.buttons["Skip"])
    app.buttons["Skip"].tap()
    app.buttons["Try the demos"].tap()
    wait(element("length"), "back on Play")
    XCTAssertEqual(element("clipName").label, "Kick")
  }

  func testTheLicencesOpen() {
    open("Settings", shows: "thisPhone")
    app.buttons["Licences"].tap()
    wait(app.buttons["Inter"])
    check("licences", scrolls: false)
    save("Settings-Licences")
    app.buttons["Inter"].tap()
    wait(app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'SIL Open Font'")).firstMatch)
    app.buttons["Licences"].firstMatch.tap()
    wait(app.buttons["Inter"])
  }
}
