/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import XCTest

/// Who leaves Play, and what does not: with the real shell.
final class ShellTests: AppTestCase {
  /// A one-shot of 30 s, which plays on with no finger on the screen.
  private func startLongClip() {
    launch(["clip": "engine"])
    XCTAssertEqual(play.label, "Play")
    play.tap()
    assertPlaying()
  }

  private func assertPlaying(file: StaticString = #filePath, line: UInt = #line) {
    XCTAssertEqual(play.label, "Stop", file: file, line: line)
  }

  private func assertStopped(_ what: String, file: StaticString = #filePath, line: UInt = #line) {
    XCTAssert(play.waitForExistence(timeout: 10), file: file, line: line)
    XCTAssertEqual(play.label, "Play", what, file: file, line: line)
  }

  private func closePanel() {
    app.buttons["Done"].firstMatch.tap()
    XCTAssert(app.buttons["Done"].waitForNonExistence(timeout: 10))
  }

  func testALineSaysHowToStopAPlayingLongOneShot() {
    let hint = app.staticTexts["Press and hold to stop, tap to restart"]
    launch(["clip": "engine"])
    XCTAssertFalse(hint.exists)
    play.tap()
    XCTAssert(hint.waitForExistence(timeout: 5))
    app.buttons["Loop"].tap()
    XCTAssertFalse(hint.exists)
  }

  func testScrollHasNoPlayButtonButARing() {
    launch(["clip": "switch", "mode": "scroll"])
    XCTAssertFalse(play.exists)
    let dial = element("dial")
    XCTAssertEqual(dial.label, "Ring")
    XCTAssertEqual(dial.value as? String, "Drag the ring around")
    // Along the bottom of the ring, through more than one step.
    let start = dial.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.9))
    start.press(
      forDuration: 0.1,
      thenDragTo: dial.coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: 0.5)))
    XCTAssertNotEqual(dial.value as? String, "Drag the ring around")
  }

  func testAClipPickedInTheListIsOpened() {
    launch(["clip": "kick"])
    element("clipName").tap()
    element("row.gear").tap()
    XCTAssert(app.buttons["Done"].waitForNonExistence(timeout: 10))
    XCTAssertEqual(element("clipName").label, "Gear")
  }

  func testAScreenReaderGoesThroughPlayFromTopToBottom() {
    launch(["clip": "kick"])
    let order = app.buttons.allElementsBoundByIndex.map(\.label)
    let expected = [
      "Connect", "Previous clip", "Kick", "Next clip", "Play", "One-shot", "Hold", "Loop",
      "Scroll", "Simulate a simpler phone",
    ]
    XCTAssertEqual(order.filter(expected.contains).prefix(expected.count), expected[...])
  }

  func testAnotherTabStopsTheClip() {
    for tab in ["Learn", "Settings"] {
      startLongClip()
      // By name alone: on a wide phone the system's tab bar is not one to a test. "Play" is the
      // tab's button, as the play button says "Stop" or is not there.
      app.buttons[tab].firstMatch.tap()
      XCTAssert(play.waitForNonExistence(timeout: 10))
      app.buttons["Play"].firstMatch.tap()
      assertStopped(tab)
    }
  }

  func testEveryPanelStopsTheClip() {
    for panel in ["clipName", "simpler"] {
      startLongClip()
      element(panel).tap()
      XCTAssert(app.buttons["Done"].firstMatch.waitForExistence(timeout: 10))
      closePanel()
      assertStopped(panel)
    }
  }

  func testTheConnectionPanelAndTheWayInStopTheClip() {
    launch(["desktop": "paired", "clip": "engine_run"])
    play.tap()
    assertPlaying()
    element("connect").tap()
    XCTAssert(app.buttons["Done"].firstMatch.waitForExistence(timeout: 10))
    closePanel()
    assertStopped("panel")
    startLongClip()
    element("connect").tap()
    XCTAssert(app.buttons["Continue"].waitForExistence(timeout: 10))
    app.swipeDown(velocity: .fast)
    XCTAssert(app.buttons["Continue"].waitForNonExistence(timeout: 10))
    assertStopped("way in")
  }

  func testAnotherClipStopsTheClip() {
    startLongClip()
    app.buttons["Previous clip"].tap()
    app.buttons["Next clip"].tap()
    assertStopped("arrows")
  }

  func testASwipeOnTheNameChangesTheClipAndStopsIt() {
    startLongClip()
    let name = element("clipName")
    XCTAssertEqual(name.label, "engine_run")
    name.swipeLeft()
    XCTAssertEqual(name.label, "Kick", "the list wraps around")
    name.swipeRight()
    XCTAssertEqual(name.label, "engine_run")
    assertStopped("swipe")
  }

  func testAnotherModeStopsTheClip() {
    startLongClip()
    app.buttons["Hold"].tap()
    assertStopped("mode")
  }

  func testTheBackgroundStopsTheClip() {
    startLongClip()
    // Another app in front: not every phone has a home button to press.
    XCUIApplication(bundleIdentifier: "com.apple.Preferences").activate()
    XCTAssert(app.wait(for: .runningBackground, timeout: 10))
    app.activate()
    assertStopped("background")
  }

  func testAnotherAppearanceAndTurningThePhoneDoNotStopTheClip() {
    startLongClip()
    let before = XCUIDevice.shared.appearance
    XCUIDevice.shared.appearance = before == .dark ? .light : .dark
    assertPlaying()
    XCUIDevice.shared.appearance = before
    XCUIDevice.shared.orientation = .landscapeLeft
    assertPlaying()
    let window = app.windows.firstMatch.frame
    XCTAssertLessThan(window.width, window.height, "a phone that is not unfolded stays upright")
    XCUIDevice.shared.orientation = .portrait
    assertPlaying()
  }

  func testHoldStopsOnReleaseAndAOneShotIsStoppedByHolding() {
    launch(["clip": "engine", "mode": "hold"])
    play.press(forDuration: 1)
    assertStopped("release")
    app.buttons["One-shot"].tap()
    play.tap()
    assertPlaying()
    play.press(forDuration: 1)
    assertStopped("hold")
    play.tap()
    play.tap()
    assertPlaying()
  }

  func testOutsideTheButtonNothingStarts() {
    launch(["clip": "engine"])
    // Just above the button, on the ring's bars.
    play.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: -0.12)).tap()
    assertStopped("ring")
  }

  func testASwipeOverTheFrequencyRangeScrollsThePanelAndChangesNothing() {
    // At the largest text the panel scrolls.
    launch(["clip": "rowing"], simpler: "budget", largest: true)
    element("simpler").tap()
    let highest = element("Highest frequency")
    XCTAssert(highest.waitForExistence(timeout: 10))
    for _ in 0..<6 where !highest.isHittable { app.scrollViews.firstMatch.swipeUp() }
    let values = [element("Lowest frequency").value as? String, highest.value as? String]
    let before = highest.frame.minY
    // On the track, between the handles.
    let track = highest.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
      .withOffset(CGVector(dx: -120, dy: 0))
    track.press(forDuration: 0.05, thenDragTo: track.withOffset(CGVector(dx: 0, dy: 150)))
    XCTAssertGreaterThan(highest.frame.minY, before + 40, "the panel scrolls")
    XCTAssertEqual(
      [element("Lowest frequency").value as? String, highest.value as? String], values)
  }

  func testTheSimplerPhoneSurvivesARestart() {
    launch(simpler: nil)
    element("simpler").tap()
    app.buttons["Budget"].tap()
    // An earlier run may have left the phone changed.
    if app.buttons["Reset"].exists { app.buttons["Reset"].tap() }
    let emphasis = app.switches["Emphasis points"]
    XCTAssertEqual(emphasis.value as? String, "0")
    emphasis.tap()
    XCTAssertEqual(emphasis.value as? String, "1")
    let highest = element("Highest frequency")
    let start = highest.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
    start.press(forDuration: 0.1, thenDragTo: start.withOffset(CGVector(dx: -80, dy: 0)))
    let range = highest.value as? String
    XCTAssertNotEqual(range, "100 %")
    closePanel()
    XCTAssertEqual(element("simpler").label, "Like a budget phone")

    app.terminate()
    launch(simpler: nil)
    XCTAssertEqual(element("simpler").label, "Like a budget phone")
    element("simpler").tap()
    XCTAssertEqual(app.switches["Emphasis points"].value as? String, "1")
    XCTAssertEqual(element("Highest frequency").value as? String, range)
    save("Simpler-2")
    app.buttons["Reset"].tap()
    XCTAssertEqual(app.switches["Emphasis points"].value as? String, "0")
    app.buttons["Off"].tap()
    closePanel()
  }
}
