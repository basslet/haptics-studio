/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import XCTest

/// The screen that only debug builds have. What it plays is felt on a phone only.
@MainActor final class HapticTestScreenTests: XCTestCase {
  func testEveryButtonAnswers() {
    continueAfterFailure = false
    let app = XCUIApplication()
    app.launchArguments = ["-hapticTest", "YES"]
    app.launch()
    for title in ["Hits 200 ms apart", "Hits 50 ms apart", "With sound, 20 times", "Stop"] {
      let button = app.buttons[title]
      if !button.waitForExistence(timeout: 5) || !button.isHittable { app.swipeUp() }
      button.tap()
    }
    app.buttons["Read the audio values"].tap()
    XCTAssert(
      app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'outputLatency'")).element.exists
    )
    let shot = XCTAttachment(screenshot: app.screenshot())
    shot.lifetime = .keepAlways
    add(shot)
  }
}
