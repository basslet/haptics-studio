/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import XCTest

/// The screen that only debug builds have. A simulator has no motor, so only the hits that go
/// through the player run here, with their sound.
@MainActor final class HapticTestScreenTests: XCTestCase {
  func testEveryButtonTakesATap() {
    continueAfterFailure = false
    let app = XCUIApplication()
    app.launchArguments = ["-hapticTest", "YES"]
    app.launch()
    let periods = [200, 150, 100, 80, 64, 50]
    let hits = ["Motor alone", "As the ring"].flatMap { way in
      periods.map { "\(way), \($0) ms apart" }
    }
    XCTAssert(app.buttons[hits[0]].waitForExistence(timeout: 5))
    for title in hits + ["For a recording", "Read the audio values", "Stop"] {
      let button = app.buttons[title]
      for _ in 0..<5 where !button.exists || !button.isHittable {
        app.swipeUp(velocity: .slow)
      }
      button.tap()
    }
    XCTAssert(
      app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'outputLatency'")).element.exists
    )
    let shot = XCTAttachment(screenshot: app.screenshot())
    shot.lifetime = .keepAlways
    add(shot)
  }
}
