/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import XCTest

/// A picture of each state the mockups show without a paired computer. Lengths the demos do
/// not have come from test clips.
final class PictureTests: AppTestCase {
  private func picture(
    _ name: String, _ arguments: [String: String], simpler: String = "off", largest: Bool = false
  ) {
    launch(arguments, simpler: simpler, largest: largest)
    save(name)
  }

  func testPlay() {
    picture("Play-OneShot", ["clip": "mallet", "elapsedMs": "900"])
    picture("Play-Hold", ["clip": "gear", "mode": "hold"])
    picture("Play-Loop", ["clip": "kick", "mode": "loop"])
    picture("Play-NoHaptics", ["clip": "gear", "noHaptics": "YES"])
    picture("Play-NoClipHaptics", ["clip": "empty"])
    picture("Play-VolumeOff", ["clip": "snow_step", "volumeOff": "YES"])
    picture("Play-Simpler", ["clip": "rowing"], simpler: "budget")
  }

  func testScroll() {
    picture("Play-Scroll", ["clip": "switch", "mode": "scroll"])
    picture(
      "Play-Scrolling", ["clip": "switch", "mode": "scroll", "gripDeg": "330", "gapMs": "120"])
  }

  func testShortAndLong() {
    picture("Short", ["clip": "toggle"])
    picture("Short-Playing", ["clip": "toggle", "elapsedMs": "40"])
    picture("Short-Loop", ["clip": "toggle", "mode": "loop"])
    picture("Long", ["clip": "engine"])
    picture("Long-Playing", ["clip": "engine", "elapsedMs": "12400"])
    picture("Long-Stop", ["clip": "engine", "elapsedMs": "12400", "halt": "YES"])
  }

  func testPanels() {
    launch(["clip": "kick"])
    element("clipName").tap()
    XCTAssert(element("row.rain").waitForExistence(timeout: 10))
    save("Play-Clips")
    launch(["clip": "rowing"], simpler: "mid-range")
    element("simpler").tap()
    XCTAssert(element("play.simpler").waitForExistence(timeout: 10))
    save("Simpler-1")
    launch(["clip": "rowing"])
    element("simpler").tap()
    XCTAssert(element("play.designed").waitForExistence(timeout: 10))
    save("Simpler-Off")
  }

  func testLargestText() {
    picture("LargeText", ["clip": "kick", "mode": "loop"], largest: true)
    picture("LargeText-Scroll", ["clip": "switch", "mode": "scroll"], largest: true)
    launch(["clip": "rowing"], simpler: "budget", largest: true)
    element("simpler").tap()
    XCTAssert(element("play.simpler").waitForExistence(timeout: 10))
    save("LargeText-Simpler")
    launch(["clip": "kick"], largest: true)
    element("clipName").tap()
    XCTAssert(element("row.kick").waitForExistence(timeout: 10))
    save("LargeText-Clips")
  }
}
