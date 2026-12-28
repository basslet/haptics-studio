/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

/// `Desktop` and Play, joined as in the app, over recorded sockets, motor and sound.
final class Paired {
  let desk = DesktopRig()
  let table = Table([clip("demo", ms: 500), clip("other", ms: 500)])
  private(set) var spoken: [String] = []
  private(set) lazy var pairing = Pairing(
    desktop: desk.desktop, model: table.model,
    wait: { [unowned self] ms, then in desk.after(ms, then) },
    announce: { [unowned self] in spoken.append(String(localized: $0)) })

  var model: PlayModel { table.model }
  var desktop: Desktop { desk.desktop }

  init(remember: Bool = false) {
    if remember { desk.memory = UserDefaults(suiteName: "pairing-\(UUID().uuidString)") }
    _ = pairing
  }

  /// Connected, with every clip of `ids` on the phone.
  func connect(_ ids: [String], current: String? = nil, older: Bool = false) {
    desk.connect(ids, current: current, older: older)
    for id in ids { desk.answer(id) }
    pairing.apply()
  }

  func emit(_ event: String, _ payload: Any? = nil) {
    desk.emit(event, payload)
    pairing.apply()
  }

  func advance(_ ms: Int) {
    desk.advance(ms)
    pairing.apply()
  }

  func lose() {
    desk.close()
    pairing.apply()
  }

  func line(at seconds: Double = 0) -> String {
    let at = model.desk.change?.at ?? Date()
    return String(localized: model.lengthLine(at: at.addingTimeInterval(seconds)))
  }
}

struct PairingTests {
  @Test func playShowsTheProjectUnderItsHeadingsAndFollowsTheDesktop() {
    let phone = Paired()
    #expect(phone.model.source == "Demos")
    phone.connect(["a", "b"], current: "b")
    #expect(phone.model.source == "Test desktop")
    #expect(phone.model.sections.map(\.title) == ["Cases"])
    #expect(phone.model.clips.map(\.id) == ["a", "b"] && phone.model.openID == "b")
    #expect(phone.model.desk.computer == "studio" && phone.model.desk.isLive)
  }

  @Test func aClipIsListedAndCannotBePlayedWhileItIsLoading() {
    let phone = Paired()
    phone.desk.connect(["a", "b"])
    phone.pairing.apply()
    #expect(phone.model.clips.map(\.name) == ["Name a", "Name b"])
    #expect(phone.model.desk.states["a"] == .loading && phone.line() == "loading")
    phone.table.press()
    #expect(phone.model.playing == nil && phone.table.rig.take() == [])
    phone.desk.answer("a")
    phone.pairing.apply()
    #expect(phone.model.desk.states["a"] == .loaded && phone.line() != "loading")
  }

  @Test func aClipThatCouldNotBeLoadedSaysSo() {
    let phone = Paired()
    phone.desk.connect(["a"])
    phone.advance(Timing.replyMs * Timing.tries)
    #expect(phone.model.desk.states["a"] == .failed)
    #expect(phone.line() == "could not be loaded")
  }

  @Test func aClipOpenedOnTheDesktopStopsThePlayingOneAndOpens() {
    let phone = Paired()
    phone.connect(["a", "b"])
    phone.table.press()
    phone.table.release()
    #expect(phone.model.playing == .play)
    phone.emit("current_clip", ["currentClipId": "b"])
    #expect(phone.model.openID == "b" && phone.model.playing == nil)
  }

  @Test func aPickHereOpensOnTheDesktopAndNeverJumpsBack() {
    let phone = Paired()
    phone.connect(["a", "b", "c"])
    _ = phone.desk.link.take()
    phone.model.open("b")
    phone.model.step(1)
    #expect(
      phone.desk.link.take().filter { $0.hasPrefix("set") } == [
        "set_current_clip b", "set_current_clip c",
      ])
    // The first pick comes back after the second was made.
    phone.emit("current_clip", ["currentClipId": "b"])
    #expect(phone.model.openID == "c")
  }

  @Test func theOpenClipDeletedOnTheDesktopLeavesAnotherOneOpen() {
    let phone = Paired()
    phone.connect(["a", "b", "c"], current: "b")
    phone.emit("current_project", DesktopRig.project(["a", "c"], current: "b"))
    #expect(phone.model.clip != nil && phone.model.openID == "a")
    phone.model.step(1)
    #expect(phone.model.openID == "c")
  }

  @Test func anEditDuringAPlayLetsItEndAsItBegan() {
    let phone = Paired()
    phone.connect(["a"])
    let before = phone.model.clip
    phone.table.press()
    phone.table.release()
    phone.desk.update("a", clip: "clipTrimmed")
    phone.desk.answerHaptics("a", clip: "clipTrimmed")
    phone.desk.answerSound("a")
    phone.pairing.apply()
    #expect(phone.model.playing == .play && phone.model.lit?.clip == before)
    #expect(phone.model.clip != before)
  }

  @Test func thePlayerGetsEveryClip() {
    let phone = Paired()
    phone.connect(["a"])
    #expect(phone.table.rig.prepared.contains { $0.hasPrefix("motor") })
    let count = phone.table.rig.prepared.count
    phone.desk.update("a", clip: "clipTrimmed")
    phone.desk.answerHaptics("a", clip: "clipTrimmed")
    phone.desk.answerSound("a")
    #expect(phone.table.rig.prepared.count > count, "before the screen hears of it")
  }

  @Test func theAgeOfTheLastChangeIsSaidForItsClip() {
    let phone = Paired()
    phone.connect(["a", "b"])
    let length = phone.line()
    phone.desk.update("a", clip: "clipTrimmed")
    phone.desk.answerHaptics("a", clip: "clipTrimmed")
    phone.desk.answerSound("a")
    phone.pairing.apply()
    #expect(phone.line(at: 4).hasSuffix(", updated 4 s ago"), "\(phone.line(at: 4))")
    #expect(phone.line(at: 150).hasSuffix(", updated >2 min ago"))
    let at = phone.model.desk.change!.at.addingTimeInterval(150)
    let spoken = String(localized: phone.model.spokenLine(at: at))
    #expect(spoken.hasSuffix(", updated more than 2 minutes ago"), "\(spoken)")
    let value = String(localized: phone.model.spokenLength)
    #expect(!value.contains("updated"), "no control reads the age out")
    phone.model.open("b")
    #expect(phone.line(at: 4) == length)
  }

  @Test func disconnectBringsTheDemosBack() {
    let phone = Paired()
    phone.connect(["a"])
    phone.desktop.disconnect()
    phone.pairing.apply()
    #expect(phone.model.source == "Demos" && phone.model.clips.map(\.id) == ["demo", "other"])
    #expect(phone.model.openID == "demo" && phone.model.desk.computer == nil)
  }

  @Test func aProjectWithoutClipsIsAStateOfItsOwn() {
    let phone = Paired()
    #expect(!phone.model.desk.isEmptyProject)
    phone.connect([])
    #expect(phone.model.desk.isEmptyProject && phone.model.source == "Test desktop")
  }

  @Test func aShortLossPassesQuietly() {
    let phone = Paired()
    phone.connect(["a"])
    phone.lose()
    #expect(phone.model.desk.note == nil && phone.model.desk.isRetrying)
    #expect(phone.line().hasSuffix(", trying again"), "\(phone.line())")
    #expect(phone.model.clips.map(\.id) == ["a"] && phone.model.desk.states["a"] == .loaded)
    phone.advance(Timing.firstRetryMs)
    phone.emit("auth_granted")
    phone.advance(Timing.lostNoteMs)
    #expect(phone.model.desk.note == nil && !phone.model.desk.isRetrying)
    #expect(phone.spoken == ["Connected to studio"], "nothing about the short loss")
  }

  @Test func aLastingLossIsSaidOnceAndTheClipsStay() {
    let phone = Paired()
    phone.connect(["a"])
    phone.lose()
    phone.advance(Timing.lostNoteMs)
    phone.advance(Timing.longestRetryMs)
    #expect(phone.model.desk.note == .lost && !phone.model.desk.isRetrying)
    #expect(phone.model.clips.map(\.id) == ["a"])
    #expect(phone.spoken == ["Connected to studio", "Connection lost. Clips still play."])
  }

  @Test func aLostProjectWithoutClipsPromisesNone() {
    let phone = Paired()
    phone.connect([])
    phone.lose()
    phone.advance(Timing.lostNoteMs)
    #expect(phone.model.desk.isEmptyProject && phone.model.desk.note == .unreached)
  }

  @Test func aLostProjectWithNothingToPlayPromisesNoneEither() {
    let phone = Paired()
    phone.connect(["a"])
    phone.emit("clip_update", ["clipId": "a", "haptic": NSNull()])
    phone.lose()
    phone.advance(Timing.lostNoteMs)
    #expect(phone.model.clips.map(\.id) == ["a"] && phone.model.desk.note == .unreached)
  }

  @Test func anOlderDesktopIsNamed() {
    let phone = Paired()
    phone.connect(["a"], older: true)
    #expect(phone.model.desk.note == .older)
  }

  @Test func aPairedComputerThatIsNotThereIsSaidToBeSo() {
    let phone = Paired(remember: true)
    phone.connect(["a"])
    phone.desktop.disconnect()
    phone.desktop.connect(to: DesktopRig.computer)
    phone.desk.close()
    phone.pairing.apply()
    #expect(phone.model.desk.computer == "studio" && !phone.model.desk.isLive)
  }

  @Test func aStartWithTheComputerAwayIsSaidAsItIs() {
    let phone = Paired()
    phone.connect(["a"])
    phone.desktop.disconnect()
    phone.pairing.apply()
    phone.desktop.connect(to: DesktopRig.computer)
    phone.desk.close()
    phone.pairing.apply()
    phone.advance(Timing.lostNoteMs)
    #expect(phone.model.desk.note == .unreached)
    #expect(phone.spoken.last == "No answer from the computer. Trying again.")
    #expect(
      String(localized: phone.desktop.words) == "No answer. Is Haptics Studio open on the computer?"
    )
  }

  @Test func aRefusalWhilePairedIsSaidOnce() {
    let phone = Paired()
    phone.connect(["a"])
    phone.desk.isRefused = true
    phone.lose()
    #expect(phone.model.desk.note == .refused)
    phone.desktop.wake()
    phone.pairing.apply()
    phone.lose()
    #expect(phone.spoken == ["Connected to studio", "Network access is off."])
  }

  @Test func aCodeAskedForAgainIsSaidOnce() {
    let phone = Paired()
    phone.connect(["a"])
    phone.lose()
    phone.desktop.wake()
    phone.emit("auth_required")
    #expect(phone.model.desk.note == .code)
    phone.desktop.send(code: "0000")
    phone.emit("auth_request", ["status": "error"])
    #expect(phone.spoken == ["Connected to studio", "The computer asks for its code."])
  }

  @Test func aLossIsSaidOfAClipThatHasNothingToPlayToo() {
    let phone = Paired()
    phone.desk.connect(["a"])
    phone.lose()
    #expect(phone.line() == "loading, trying again")
    #expect(String(localized: phone.model.spokenLength) == "loading")
    phone.desktop.wake()
    phone.emit("auth_granted")
    phone.emit("get_clip", DesktopRig.reply("clipWithoutHaptics", ["clipId": "a"]))
    let empty = phone.line()
    phone.lose()
    #expect(phone.line() == "\(empty), trying again", "\(phone.line())")
    #expect(String(localized: phone.model.spokenLength) == empty)
  }

  @Test func aDesktopWithNoProjectOpenIsNamedAndTheDemosStay() {
    let phone = Paired()
    phone.connect(["a"])
    phone.emit("project_close")
    #expect(phone.model.desk.note == .noProject && phone.model.source == "Demos")
    #expect(!phone.model.desk.isEmptyProject)
    phone.emit("current_project", DesktopRig.project(["a"]))
    #expect(phone.model.desk.note == nil)
  }

  @Test func theChipOpensThePanelOnceThePhoneIsPaired() {
    let phone = Paired()
    phone.model.openConnection()
    #expect(phone.model.panel == .pair)
    phone.model.panel = nil
    phone.connect(["a"])
    phone.model.openConnection()
    #expect(phone.model.panel == .connect)
  }

  @Test func theWayInClosesOnceThePhoneIsConnected() {
    let phone = Paired()
    phone.model.tab = .settings
    phone.model.panel = .pair
    phone.connect(["a"])
    #expect(phone.model.panel == nil && phone.model.tab == .play)
  }

  @Test func theAppIsToldOfTheDesktopWithoutBeingAsked() async throws {
    let phone = Paired()
    phone.pairing.watch()
    phone.desk.connect(["a"])
    let end = ContinuousClock.now + .seconds(60)
    while phone.model.source != "Test desktop" {
      try #require(ContinuousClock.now < end, "Play was not told")
      try await Task.sleep(for: .milliseconds(10))
    }
  }
}
