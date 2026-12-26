/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

/// Lesson steps and the test tap, with a recorded motor and sound.
struct StageTests {
  private let rig = Rig()
  private let model: PlayModel

  init() {
    model = PlayModel(
      player: rig.player,
      phones: SimplerPhones(UserDefaults(suiteName: "stage-\(UUID().uuidString)")!),
      sections: [
        ClipSection(title: nil, clips: [clip("one", ms: 2000), clip("two", ms: 2000)])
      ],
      now: { [rig] in rig.now }, wait: { [rig] ms, then in rig.after(ms, then) })
    // A phone without emphasis would play "plain" in place of the clip as designed.
    model.library = ["strong", "subtle", "three_clicks", "rowing"].map {
      var one = clip($0, ms: 1500, sound: nil)
      one.withoutEmphasis = clip("plain", ms: 1500).ahap
      one.shape.emphasis = [.init(ms: 0, amplitude: 1, frequency: 1)]
      return one
    }
  }

  private func press(_ id: String) {
    model.stage(id)
    model.send(.press(finger: 1), to: .lesson)
    model.send(.release(finger: 1), to: .lesson)
  }

  private func motorCalls() -> [String] {
    rig.take().filter { $0.hasPrefix("motor p") || $0.hasPrefix("motor s") }
  }

  private func startStep() {
    model.tab = .learn
    model.learnPath = [.step(.basics, 1)]
    _ = rig.take()
  }

  @Test func theStepsClipsAreReadyBeforeAPress() {
    model.tab = .learn
    model.learnPath = [.step(.basics, 1)]
    #expect(rig.prepared.contains("motor strong") && rig.prepared.contains("motor subtle"))
  }

  @Test func aLessonsButtonPlaysItsClipOnceWhateverPlayIsSetTo() {
    model.mode = .loop
    model.pick(.budget)
    startStep()
    press("subtle")
    #expect(motorCalls() == ["motor play subtle"])
    #expect(model.playing == .lesson && model.stagedID == "subtle")
    #expect(model.ring(.lesson, of: model.clip(of: .lesson)).dots.count == 1, "as designed")
    rig.advance(1500)
    #expect(model.playing == nil)
  }

  @Test func theOtherButtonStopsTheFirst() {
    startStep()
    press("strong")
    press("subtle")
    #expect(motorCalls() == ["motor play strong", "motor stop strong", "motor play subtle"])
  }

  enum Way: CaseIterable { case step, done, tab, background }

  @Test(arguments: Way.allCases)
  func leavingStopsTheClip(_ way: Way) {
    startStep()
    press("strong")
    _ = rig.take()
    switch way {
    case .step: model.learnPath.append(.step(.basics, 2))
    case .done: model.learnPath = []
    case .tab: model.tab = .play
    case .background: model.leave()
    }
    #expect(motorCalls() == ["motor stop strong"])
    #expect(model.playing == nil && model.lit == nil)
  }

  @Test func leavingThisPhoneStopsTheTestTap() {
    model.tab = .settings
    model.settingsPath = [.phone]
    press("three_clicks")
    _ = rig.take()
    model.settingsPath = []
    #expect(motorCalls() == ["motor stop three_clicks"])
  }

  /// The tab empties the stage and the path stays: coming back fills it again.
  @Test(arguments: [PlayModel.Tab.learn, .settings])
  func aScreenLeftForPlayHasItsClipsAgain(_ tab: PlayModel.Tab) {
    model.learnPath = [.step(.basics, 1)]
    model.settingsPath = [.phone]
    model.tab = tab
    model.tab = .play
    #expect(model.stage.isEmpty)
    model.tab = tab
    let id = tab == .learn ? "subtle" : "three_clicks"
    _ = rig.take()
    press(id)
    #expect(motorCalls() == ["motor play \(id)"])
  }

  @Test func asecondTapAddsNoStep() {
    let first = LearnRoute.step(.basics, 0)
    model.push(first, on: nil)
    model.push(first, on: nil)
    #expect(model.learnPath == [first])
    model.push(.step(.basics, 1), on: first)
    model.push(.step(.basics, 1), on: first)
    #expect(model.learnPath == [first, .step(.basics, 1)])
    model.push(SettingsRoute.licences, on: nil)
    model.push(SettingsRoute.licences, on: nil)
    #expect(model.settingsPath == [.licences])
  }

  /// The first screen plays its demo once, whatever Play is set to and whatever it has open.
  @Test(arguments: [PlayMode.oneshot, .loop, .scroll], [["one"], []])
  func theFirstScreenPlaysItsDemo(_ mode: PlayMode, _ open: [String]) {
    model.mode = mode
    model.pick(.budget)
    model.show(
      [ClipSection(title: nil, clips: open.map { clip($0, ms: 2000) })], open: nil,
      project: "Game")
    model.isAtStart = true
    _ = rig.take()
    press("rowing")
    #expect(motorCalls() == ["motor play rowing"])
    #expect(model.playing == .lesson)
    model.isAtStart = false
    #expect(motorCalls() == ["motor stop rowing"])
    #expect(model.stage.isEmpty && model.openID == open.first)
  }

  @Test func aPickOnTheComputerWhileTheFirstScreenShowsStays() {
    let phone = Paired()
    phone.connect(["a", "b"])
    phone.model.isAtStart = true
    _ = phone.desk.link.take()
    phone.emit("current_clip", ["currentClipId": "b"])
    phone.model.isAtStart = false
    #expect(phone.model.openID == "b")
    #expect(phone.desk.link.take().allSatisfy { !$0.hasPrefix("set") })
  }

  @Test func backOnPlayItsOwnClipPlays() {
    startStep()
    press("strong")
    model.tab = .play
    _ = rig.take()
    model.send(.press(finger: 2))
    #expect(motorCalls() == ["motor play one"])
  }

  @Test func aClipPickedOnTheComputerDoesNotTakeTheLessonsPlace() {
    startStep()
    press("strong")
    _ = rig.take()
    model.show(model.sections, open: "two", project: "Game")
    #expect(motorCalls() == [], "the lesson's clip plays on")
    #expect(model.playing == .lesson && model.openID == "two")
    rig.advance(1500)
    press("strong")
    #expect(motorCalls() == ["motor play strong"])
    model.tab = .play
    _ = rig.take()
    model.send(.press(finger: 2))
    #expect(motorCalls() == ["motor play two"])
  }
}
