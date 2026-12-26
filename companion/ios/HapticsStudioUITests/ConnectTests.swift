/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import XCTest

/// The first start and the way to a computer, against a desktop made up in the app: nothing
/// touches the network. A picture of each state the mockups show.
final class ConnectTests: AppTestCase {
  private var chip: XCUIElement { element("connect") }

  func testTheFirstStartIsShownOnce() {
    launchFresh()
    wait(app.buttons["Skip"])
    save("Start")
    element("lesson.rowing").tap()
    wait(app.buttons["Continue"], "a press turns Skip into Continue")
    save("Start-Pressed")
    app.buttons["Continue"].tap()
    wait(app.buttons["Connect to a computer"])
    save("Start-Choose")
    app.buttons["Try the demos"].tap()
    wait(element("length"))
    app.terminate()
    launchFresh(reset: false)
    wait(element("length"), "Play at once")
    XCTAssertFalse(app.buttons["Skip"].exists)
  }

  func testTheFirstScreenAsksForTheVolumeAndStillTakesThePress() {
    launchFresh(["volumeOff": "YES"])
    wait(app.buttons["Skip"])
    let note = app.staticTexts[
      "Your volume is off. Turn it up with the side buttons to hear the clip too."]
    XCTAssert(note.exists)
    save("Start-VolumeOff")
    element("lesson.rowing").tap()
    wait(app.buttons["Continue"])
  }

  func testFromTheFirstStartToAPairedComputer() {
    launchFresh()
    wait(app.buttons["Skip"])
    app.buttons["Skip"].tap()
    wait(app.buttons["Connect to a computer"])
    app.buttons["Connect to a computer"].tap()
    wait(app.buttons["Continue"])
    save("Connect-Intro")
    app.buttons["Continue"].tap()
    let computer = app.buttons.containing(.staticText, identifier: "MacBook Pro").firstMatch
    wait(computer)
    save("Connect-Find")
    computer.tap()
    let field = app.textFields["Code"]
    wait(field)
    field.typeText("4827")
    save("Connect-Code")
    field.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 4) + "0000")
    app.buttons["Connect"].firstMatch.tap()
    wait(app.staticTexts["That code is not right. Type it again."])
    // The field still takes the keys, and only four digits of what comes.
    field.typeText("48 27 99")
    XCTAssertEqual(field.value as? String, "4827")
    app.buttons["Connect"].firstMatch.tap()
    wait(app.staticTexts["Objects"], "paired Play")
    XCTAssertEqual(chip.label, "MacBook Pro")
    XCTAssertEqual(element("clipName").label, "drawer_open")
  }

  func testATypedAddressThatIsWrongStaysAndSaysWhy() {
    launch(ready: "connect")
    chip.tap()
    wait(app.buttons["Continue"])
    app.buttons["Continue"].tap()
    wait(app.buttons["Type the address instead"])
    app.buttons["Type the address instead"].tap()
    let field = app.textFields["Address"]
    wait(field)
    // Above the text, still inside the field's box.
    field.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0))
      .withOffset(CGVector(dx: 0, dy: -12)).tap()
    field.typeText("192.168.1")
    app.buttons["Connect"].firstMatch.tap()
    wait(element("problem"))
    XCTAssertEqual(field.value as? String, "192.168.1")
    field.typeText(".20")
    XCTAssertFalse(element("problem").exists)
    save("Connect-Address")
    app.buttons["Connect"].firstMatch.tap()
    wait(app.textFields["Code"], "the code")
    app.buttons["Back"].tap()
    wait(app.textFields["Address"])
    XCTAssertEqual(app.textFields["Address"].value as? String, "192.168.1.20")
  }

  private func search(_ desktop: String) {
    launch(["desktop": desktop], ready: "connect")
    chip.tap()
    wait(app.buttons["Continue"])
    app.buttons["Continue"].tap()
  }

  func testNothingFoundNamesTheNextSteps() {
    search("nothing")
    wait(app.staticTexts["No computer found"])
    XCTAssert(app.buttons["Look again"].exists)
    XCTAssert(app.buttons["Type the address instead"].exists)
    let own = "under Local Network on the phone"
    XCTAssert(app.staticTexts.containing(NSPredicate(format: "label CONTAINS %@", own)).count > 0)
    save("Connect-None")
  }

  func testARefusalLeadsToTheSettings() {
    search("refused")
    let computer = app.buttons.containing(.staticText, identifier: "MacBook Pro").firstMatch
    wait(computer)
    computer.tap()
    wait(app.staticTexts["Network access is off"])
    XCTAssert(app.buttons["Open settings"].exists)
    XCTAssertFalse(app.buttons["Type the address instead"].exists, "typing would not help")
    save("Connect-Refused")
    app.buttons["Back to the demos"].tap()
    wait(element("length"))
  }

  func testPairedPlay() {
    launch(["desktop": "paired"])
    XCTAssertEqual(chip.label, "MacBook Pro")
    XCTAssertEqual(chip.value as? String, "Connected")
    XCTAssert(element("length").label.contains("updated"), element("length").label)
    XCTAssertFalse(element("note").exists, "a desktop that is up to date")
    save("Paired-Play")
    element("clipName").tap()
    wait(element("row.gate_open"))
    XCTAssert(app.staticTexts["Doors"].exists)
    XCTAssert(app.staticTexts["7 clips on MacBook Pro"].exists)
    save("Paired-Clips")
    element("row.gate_open").tap()
    XCTAssert(element("row.gate_open").waitForNonExistence(timeout: 30))
    XCTAssertEqual(element("length").label, "no haptics yet")
    save("Paired-Empty")
  }

  func testAProjectWithoutClipsIsSaidToBeSo() {
    launch(["desktop": "noclips"], ready: "connect")
    wait(app.staticTexts["No clips yet"])
    XCTAssertFalse(element("play.play").exists)
    save("Paired-NoClips")
  }

  func testThePanelAndDisconnect() {
    launch(["desktop": "paired"])
    chip.tap()
    wait(app.buttons["Disconnect"])
    XCTAssertEqual(element("status").label, "Connected")
    XCTAssert(app.staticTexts["You can connect again without a code."].exists)
    save("Paired-Link")
    app.buttons["Disconnect"].tap()
    wait(app.buttons["Connect to another computer"])
    XCTAssertEqual(element("status").label, "Not connected")
    app.buttons["Done"].tap()
    wait(app.staticTexts["Demos"], "the demos again")
    XCTAssertEqual(chip.label, "Connect")
    chip.tap()
    wait(app.buttons["Connect"].firstMatch)
    app.buttons["Connect"].firstMatch.tap()
    wait(app.buttons["Disconnect"], "again, without a code")
  }

  /// A finger that goes up the panel, from where its state is said.
  private func dragUp() {
    let start = element("status").coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
    start.press(
      forDuration: 0.05, thenDragTo: start.withOffset(CGVector(dx: 0, dy: -200)))
  }

  func testASwipeUpClosesThePanelAndScrollsItWhereItIsTooLong() {
    launch(["desktop": "paired"])
    chip.tap()
    wait(app.buttons["Disconnect"])
    dragUp()
    XCTAssert(app.buttons["Disconnect"].waitForNonExistence(timeout: 30))
    app.terminate()
    launch(["desktop": "paired"], largest: true)
    chip.tap()
    wait(app.buttons["Disconnect"])
    XCTAssertFalse(app.buttons["Disconnect"].isHittable, "below the screen")
    dragUp()
    // The next one starts where the first left the state, or lower.
    app.swipeUp()
    XCTAssert(app.buttons["Disconnect"].isHittable)
  }

  func testSettingsOpensTheSamePanel() {
    launch(["desktop": "paired"])
    app.buttons["Settings"].firstMatch.tap()
    wait(element("computer"))
    element("computer").tap()
    wait(app.buttons["Disconnect"])
  }

  func testALostConnectionIsSaidAndTheClipsStay() {
    launch(["desktop": "lost"])
    wait(app.staticTexts["Connection lost. Clips still play."])
    XCTAssertEqual(chip.value as? String, "Not connected")
    XCTAssertEqual(element("clipName").label, "drawer_open")
    save("Paired-Lost")
    chip.tap()
    wait(app.buttons["Disconnect"])
    XCTAssertEqual(element("status").label, "Connection lost. Trying again.")
    save("Paired-LinkLost")
  }

  func testAnOlderDesktopIsNamed() {
    launch(["desktop": "older"])
    wait(app.staticTexts["Update the app on your computer."])
    save("Paired-Old")
  }

  func testAccessibilityAuditOfTheFirstStartAndTheWayIn() throws {
    launchFresh()
    wait(app.buttons["Skip"])
    try audit()
    app.buttons["Skip"].tap()
    wait(app.buttons["Connect to a computer"])
    try audit()
    app.buttons["Connect to a computer"].tap()
    wait(app.buttons["Continue"])
    try audit()
    app.buttons["Continue"].tap()
    wait(app.buttons["Type the address instead"])
    try audit()
    app.buttons["Type the address instead"].tap()
    wait(app.textFields["Address"])
    try audit()
  }

  func testAccessibilityAuditOfAPairedPhone() throws {
    launch(["desktop": "lost"])
    wait(app.staticTexts["Connection lost. Clips still play."])
    try audit()
    element("connect").tap()
    wait(app.buttons["Disconnect"])
    // Play lies dimmed behind the panel and is no part of it: the audit reads its pixels, and
    // would name that text for its contrast and for being out of a screen reader's reach.
    try audit(of: .all.subtracting([.contrast, .elementDetection]))
  }
}
