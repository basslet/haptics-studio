/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import XCTest

/// Starts the app with the launch arguments of debug builds, and saves pictures.
@MainActor
class AppTestCase: XCTestCase {
  var app = XCUIApplication()

  override func setUp() async throws {
    continueAfterFailure = true
  }

  /// `simpler` is the phone that is on; `nil` leaves what the app has kept.
  /// `ready` is what shows that the screen is there.
  func launch(
    _ arguments: [String: String] = [:], simpler: String? = "off", largest: Bool = false,
    ready: String = "length"
  ) {
    app = XCUIApplication()
    // A simulator keeps what the last test set: each one says where it starts.
    var all = ["uiTest": "YES", "testClips": "YES", "welcomed": "YES"].merging(arguments) { $1 }
    if let simpler { all["simplerPhone"] = simpler }
    app.launchArguments = all.flatMap { ["-\($0.key)", $0.value] }
    if largest {
      app.launchArguments += [
        "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL",
      ]
    }
    app.launch()
    XCTAssert(element(ready).waitForExistence(timeout: 60), ready)
  }

  /// As `launch`, but as a phone that has nothing kept, and nothing said about the first start.
  func launchFresh(_ arguments: [String: String] = [:], reset: Bool = true) {
    app = XCUIApplication()
    var all = ["uiTest": "YES"].merging(arguments) { $1 }
    if reset { all["reset"] = "YES" }
    app.launchArguments = all.flatMap { ["-\($0.key)", $0.value] }
    app.launch()
  }

  func wait(_ element: XCUIElement, _ what: String = "", line: UInt = #line) {
    XCTAssert(element.waitForExistence(timeout: 60), what, line: line)
  }

  func element(_ id: String) -> XCUIElement {
    app.descendants(matching: .any).matching(identifier: id).firstMatch
  }

  var play: XCUIElement { element("play.play") }

  /// Saved under the name of the mockup in the folder `SHOTS_DIR` names, and in the results.
  func save(_ name: String) {
    let shot = XCUIScreen.main.screenshot()
    let attachment = XCTAttachment(screenshot: shot)
    attachment.name = name
    attachment.lifetime = .keepAlways
    add(attachment)
    guard let folder = ProcessInfo.processInfo.environment["SHOTS_DIR"] else { return }
    let url = URL(filePath: folder).appending(path: "\(name).png")
    XCTAssertNoThrow(try shot.pngRepresentation.write(to: url))
  }

  /// Without the audit's guess at Dynamic Type, which names every text in a font of the app's
  /// own; `testTextFollowsTheSystemsSize` measures that instead. Without its contrast finding
  /// about the system's switch in the design's colour.
  func audit(of types: XCUIAccessibilityAuditType = .all) throws {
    try app.performAccessibilityAudit(for: types.subtracting(.dynamicType)) { issue in
      let what = issue.element?.debugDescription.prefix(300) ?? "-"
      print("AUDIT \(issue.compactDescription): \(what)")
      // These two lines shrink or break by words to stay whole, which the pictures show at
      // every size and the audit's guess does not see.
      let whole = [
        "the ring around", "Simulate a simpler phone", "Press the button.\nThis is haptics.",
      ]
      return issue.auditType == .contrast && issue.element?.elementType == .switch
        || issue.auditType == .textClipped && whole.contains(issue.element?.label ?? "")
    }
  }
}
