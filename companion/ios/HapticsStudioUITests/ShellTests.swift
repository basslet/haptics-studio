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

  func testAnotherTabStopsTheClip() {
    for tab in ["Learn", "Settings"] {
      startLongClip()
      app.tabBars.buttons[tab].tap()
      app.tabBars.buttons["Play"].tap()
      assertStopped(tab)
    }
  }

  func testEveryPanelStopsTheClip() {
    for panel in ["clipName", "simpler", "connect"] {
      startLongClip()
      element(panel).tap()
      XCTAssert(app.buttons["Done"].firstMatch.waitForExistence(timeout: 10))
      closePanel()
      assertStopped(panel)
    }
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
    XCUIDevice.shared.press(.home)
    XCTAssert(app.wait(for: .runningBackground, timeout: 10))
    app.activate()
    assertStopped("background")
  }

  func testTheScreenRebuiltByTheSystemGoesOn() {
    startLongClip()
    let before = XCUIDevice.shared.appearance
    XCUIDevice.shared.appearance = before == .dark ? .light : .dark
    assertPlaying()
    XCUIDevice.shared.appearance = before
    XCUIDevice.shared.orientation = .landscapeLeft
    assertPlaying()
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

  func testTheSimplerPhoneSurvivesARestart() {
    launch(simpler: nil)
    element("simpler").tap()
    app.buttons["Budget"].tap()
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
