/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

/// The model of Play over a recorded motor and sound, and a clock the test moves.
final class Table {
  let rig = Rig()
  let defaults: UserDefaults
  let model: PlayModel

  init(_ clips: [RenderedClip], volumeZero: Bool = false, unreadable: Set<String> = []) {
    let suite = "play-\(UUID().uuidString)"
    defaults = UserDefaults(suiteName: suite)!
    rig.isVolumeZero = volumeZero
    rig.unreadable = unreadable
    let rig = rig
    model = PlayModel(
      player: rig.player, phones: SimplerPhones(defaults),
      sections: [ClipSection(title: nil, clips: clips)],
      now: { rig.now }, wait: { ms, then in rig.after(ms, then) })
    _ = rig.take()
  }

  func press(_ voice: PlayModel.Voice = .play) { model.send(.press(finger: 1), to: voice) }
  func release(_ voice: PlayModel.Voice = .play) { model.send(.release(finger: 1), to: voice) }
}

private func three() -> [RenderedClip] {
  [clip("a", ms: 2000), clip("b", ms: 500), clip("c", ms: 500)]
}

struct PlayModelTests {
  @Test func opensTheFirstClipAndMakesItsNeighboursReady() {
    let table = Table(three() + [clip("d", ms: 100)])
    #expect(table.model.clip?.id == "a")
    #expect(
      Set(table.rig.prepared.filter { $0.hasPrefix("motor") }) == ["motor a", "motor b", "motor d"])
  }

  @Test func aPressStartsOnTouchDownAndTheClipEnds() {
    let table = Table(three())
    table.press()
    #expect(table.rig.take() == ["motor play a", "sound play a.wav"])
    #expect(table.model.playing == .play && table.model.elapsed(.play) == 0)
    table.release()
    #expect(table.rig.take() == [])
    table.rig.advance(2000)
    #expect(table.model.playing == nil)
    table.rig.advance(300)
    #expect(table.model.elapsed(.play) == nil)
  }

  @Test func aShortClipStaysLitAfterItsEnd() {
    let table = Table([clip("t", ms: 50)])
    table.rig.soundMs["t.wav"] = 10
    table.press()
    table.rig.advance(200)
    #expect(table.model.playing == nil && table.model.elapsed(.play) == 200)
    table.rig.advance(150)
    #expect(table.model.elapsed(.play) == nil)
  }

  @Test(arguments: [PlayMode.hold, .loop])
  func holdAndLoopStopOnReleaseAndOnCancel(_ mode: PlayMode) {
    let table = Table(three())
    table.model.mode = mode
    table.press()
    #expect(table.rig.take().first == "motor play a\(mode == .loop ? " repeating" : "")")
    table.release()
    #expect(table.rig.take() == ["motor stop a", "sound stop a.wav"])
    table.press()
    _ = table.rig.take()
    table.model.send(.cancel(finger: 1))
    #expect(table.rig.take() == ["motor stop a", "sound stop a.wav"])
    #expect(table.model.playing == nil && table.model.elapsed(.play) == nil)
  }

  @Test func aFingerOnAPlayingOneShotStopsItAndShowsTheSquare() {
    let table = Table(three())
    table.press()
    table.release()
    table.rig.advance(100)
    _ = table.rig.take()
    table.press()
    #expect(table.rig.take() == ["motor stop a", "sound stop a.wav"])
    #expect(table.model.halted == .play)
    table.rig.advance(500)
    table.release()
    #expect(table.rig.take() == [] && table.model.halted == nil)
  }

  @Test func aSecondFingerDoesNothing() {
    let table = Table(three())
    table.model.mode = .hold
    table.press()
    _ = table.rig.take()
    table.model.send(.press(finger: 2))
    table.model.send(.release(finger: 2))
    #expect(table.rig.take() == [] && table.model.playing == .play)
  }

  @Test func activateStartsAndStops() {
    let table = Table(three())
    table.model.mode = .loop
    table.model.send(.activate)
    #expect(table.model.playing == .play)
    table.model.send(.activate)
    #expect(table.model.playing == nil)
  }

  enum Leaving: CaseIterable {
    case otherClip, next, previous, mode, learn, settings, list, simpler, connect, background
    case interrupted
  }

  @Test(arguments: Leaving.allCases)
  func leavingPlayStopsTheClip(_ leaving: Leaving) {
    let table = Table(three())
    table.model.mode = .loop
    table.press()
    _ = table.rig.take()
    switch leaving {
    case .otherClip: table.model.open("c")
    case .next: table.model.step(1)
    case .previous: table.model.step(-1)
    case .mode: table.model.mode = .hold
    case .learn: table.model.tab = .learn
    case .settings: table.model.tab = .settings
    case .list: table.model.panel = .clips
    case .simpler: table.model.panel = .simpler
    case .connect: table.model.panel = .connect
    case .background: table.model.leave()
    case .interrupted: table.rig.onInterrupted?()
    }
    #expect(
      table.rig.take().filter { $0.contains(" stop ") } == ["motor stop a", "sound stop a.wav"])
    #expect(table.model.playing == nil && table.model.elapsed(.play) == nil)
    // Coming back does not resume it, and the finger that was down stops nothing.
    table.model.tab = .play
    table.model.panel = nil
    table.release()
    #expect(table.rig.take().filter { $0.contains(" play ") } == [])
  }

  @Test func theListAndTheOpenClipArePlainValues() {
    let table = Table(three())
    #expect(table.model.source == "Demos")
    let groups = [ClipSection(title: "Doors", clips: [clip("open", ms: 100)])]
    table.model.show(groups, open: "open", project: "Objects")
    #expect(table.model.source == "Objects" && table.model.clip?.id == "open")
  }

  @Test func theListWrapsAround() {
    let table = Table(three())
    table.model.step(-1)
    #expect(table.model.clip?.id == "c")
    table.model.step(1)
    #expect(table.model.clip?.id == "a")
  }

  @Test func anEditedLengthCountsFromThePressAfterThePlayIsOver() {
    let table = Table([clip("a", ms: 2000)])
    table.press()
    table.release()
    _ = table.rig.take()
    // Shorter than a second: a press no longer stops it.
    table.model.show([ClipSection(title: nil, clips: [clip("a", ms: 500)])], open: "a")
    #expect(table.rig.take() == [] && table.model.playing == .play)
    table.rig.advance(3000)
    table.press()
    table.release()
    _ = table.rig.take()
    table.press()
    #expect(table.rig.take().contains("motor play a"))
  }

  @Test func aClipWithoutHapticsPlaysNothing() {
    let table = Table([clip("a", ms: 0)])
    for mode in [PlayMode.oneshot, .hold, .loop, .scroll] {
      table.model.mode = mode
      table.press()
      table.model.turn(90, finger: 1)
      table.model.send(.activate)
      table.release()
    }
    #expect(table.rig.take() == [] && table.model.playing == nil)
    #expect(String(localized: table.model.lengthLine) == "no haptics yet")
  }

  @Test func theLineBesideTheLength() {
    let silent = Table([clip("a", ms: 785, sound: nil)], volumeZero: true)
    #expect(String(localized: silent.model.lengthLine) == "785 ms, no sound")
    let muted = Table([clip("a", ms: 785)], volumeZero: true)
    #expect(String(localized: muted.model.lengthLine) == "785 ms, volume off")
    let broken = Table([clip("a", ms: 785)], unreadable: ["a.wav"])
    #expect(String(localized: broken.model.lengthLine) == "785 ms, no sound")
    let long = Table([clip("a", ms: 30000)])
    long.press()
    long.rig.advance(12400)
    #expect(String(localized: long.model.lengthLine) == "12.4 of 30.0 s")
    long.model.mode = .scroll
    #expect(String(localized: long.model.lengthLine) == "30.0 s")
  }

  @Test func theGripMovesByWhatTheFingerMovedAndEveryStepHits() {
    let table = Table([clip("a", ms: 460)])
    table.model.mode = .scroll
    #expect(table.model.gripDeg == 90 && !table.model.turned)
    table.press()
    #expect(table.rig.take() == [] && table.model.gripDeg == 90)
    table.model.turn(30, finger: 1)
    #expect(table.model.gripDeg == 120 && table.model.turned && table.model.gapMs == nil)
    #expect(table.rig.take() == ["motor play a", "sound play a.wav"])
    table.rig.advance(120)
    table.model.turn(30, finger: 1)
    #expect(table.model.gapMs == 120)
    table.model.turn(30, finger: 2)
    #expect(table.model.gripDeg == 150)
    _ = table.rig.take()
    table.release()
    #expect(table.rig.take() == ["motor stop a", "sound stop a.wav"])
  }

  @Test func aScreenReaderTurnsTheRingAStepAtATime() {
    let table = Table([clip("a", ms: 2000)])
    table.model.mode = .scroll
    table.model.adjust(1)
    #expect(table.model.gripDeg == 120)
    #expect(table.rig.take() == ["motor play a", "sound play a.wav"])
    table.rig.advance(100)
    table.model.adjust(-1)
    #expect(table.model.gripDeg == 90)
    #expect(table.rig.take().contains("motor play a"))
    // A finger that comes down takes over.
    table.press()
    table.model.turn(30, finger: 1)
    #expect(table.model.gripDeg == 120)
  }

  @Test func theSimplerPhoneIsReadyBeforeThePress() {
    let table = Table([clip("a", ms: 2000)])
    table.model.pick(.budget)
    #expect(table.rig.player.simpler == Simpler.preset(.budget, for: .ahap))
    let ready = table.rig.prepared.count
    table.press()
    #expect(table.rig.prepared.count == ready)
  }

  @Test func thePanelPlaysAsDesignedAndAsTheSimplerPhoneOneAtATime() {
    let table = Table([clip("a", ms: 2000)])
    table.model.pick(.budget)
    table.model.panel = .simpler
    _ = table.rig.take()
    table.press(.designed)
    table.release(.designed)
    #expect(table.model.playing == .designed)
    _ = table.rig.take()
    table.press(.simpler)
    #expect(table.rig.take().prefix(2) == ["motor stop a", "sound stop a.wav"])
    #expect(table.model.playing == .simpler && table.model.elapsed(.designed) == nil)
    table.model.panel = nil
    #expect(table.model.playing == nil)
  }

  @Test func theSettingsOfTheSimplerPhonesSurviveARestart() {
    let table = Table(three())
    table.model.pick(.midRange)
    var settings = Simpler.preset(.midRange, for: .ahap)
    settings.range = FrequencyRange(40, 50)
    table.model.change(settings)
    #expect(table.model.phones.isChanged && table.rig.player.simpler == settings)

    let again = SimplerPhones(table.defaults)
    #expect(again.selected == .midRange && again.active == settings)
    #expect(again.settings(.budget) == Simpler.preset(.budget, for: .ahap))

    table.model.reset()
    #expect(!table.model.phones.isChanged)
    #expect(table.rig.player.simpler == Simpler.preset(.midRange, for: .ahap))
    table.model.pick(nil)
    #expect(table.rig.player.simpler == nil && SimplerPhones(table.defaults).selected == nil)
  }

  @Test func theRingIsDrawnAsItPlays() {
    let table = Table([clip("a", ms: 2000)])
    var loud = three()[0]
    loud.shape.emphasis = [.init(ms: 0, amplitude: 1, frequency: 1)]
    table.model.show([ClipSection(title: nil, clips: [loud])], open: "a")
    #expect(table.model.ring(.play).dots.count == 1)
    table.model.pick(.budget)
    #expect(table.model.ring(.play).dots.isEmpty)
    #expect(table.model.ring(.designed).dots.count == 1)
  }
}
