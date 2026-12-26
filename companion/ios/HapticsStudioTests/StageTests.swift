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
    model.library = [clip("strong", ms: 1500, sound: nil), clip("subtle", ms: 1500, sound: nil)]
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
    model.put(onStage: ["strong", "subtle"])
    _ = rig.take()
  }

  @Test func theStepsClipsAreReadyBeforeAPress() {
    model.put(onStage: ["strong", "subtle"])
    #expect(rig.prepared.contains("motor strong") && rig.prepared.contains("motor subtle"))
  }

  @Test func aLessonsButtonPlaysItsClipOnceWhateverPlayIsSetTo() {
    model.mode = .loop
    model.pick(.old)
    startStep()
    press("subtle")
    #expect(motorCalls() == ["motor play subtle"])
    #expect(model.playing == .lesson && model.stagedID == "subtle")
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
    model.put(onStage: ["strong"])
    press("strong")
    _ = rig.take()
    model.settingsPath = []
    #expect(motorCalls() == ["motor stop strong"])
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
