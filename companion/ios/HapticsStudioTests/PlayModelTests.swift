/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Testing
import UIKit

@testable import HapticsStudio

/// The model of Play over a recorded motor and sound, and a clock the test moves.
final class Table {
  let rig = Rig()
  let defaults: UserDefaults
  let model: PlayModel

  init(_ clips: [Clip], volumeZero: Bool = false, unreadable: Set<String> = []) {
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

private func three() -> [Clip] {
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

  @Test func inLoopTheLineCountsEveryTurn() {
    let table = Table([clip("a", ms: 4000)])
    table.model.mode = .loop
    table.press()
    table.rig.advance(3000)
    #expect(String(localized: table.model.lengthLine) == "3.0 of 4.0 s")
    table.rig.advance(2500)
    #expect(String(localized: table.model.lengthLine) == "1.5 of 4.0 s")
  }

  @Test(arguments: [500, 30000])
  func anEditDuringAPlayLeavesItsRingAndItsEndAsTheyStarted(_ ms: Int) {
    let table = Table([clip("a", ms: 2000)])
    table.press()
    table.release()
    let started = table.model.ring(.play, of: table.model.clip)
    table.rig.advance(1000)
    table.model.show([ClipSection(title: nil, clips: [clip("a", ms: ms)])], open: "a")
    #expect(table.model.ring(.play, of: table.model.shown(.play)) == started)
    #expect(String(localized: table.model.lengthLine) == "1.0 of 2.0 s")
    table.rig.advance(1000 + Double(Constants.minLitMs))
    #expect(table.model.playing == nil && table.model.elapsed(.play) == nil)
    #expect(table.model.ring(.play, of: table.model.shown(.play)) != started)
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
    // Nor does a second finger lose the time since the last hit.
    table.model.send(.press(finger: 2))
    table.model.send(.release(finger: 2))
    table.rig.advance(200)
    table.model.turn(30, finger: 1)
    #expect(table.model.gapMs == 200)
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

  @Test func aTapOnTheClipThatIsShownPicksItToo() {
    let table = Table(three())
    var picked: [String] = []
    table.model.onPick = { picked.append($0) }
    table.press()
    _ = table.rig.take()
    // The desktop may have none open.
    table.model.open("a")
    #expect(picked == ["a"])
    #expect(table.model.playing == .play && table.rig.take() == [], "it plays on")
    table.model.open("gone")
    #expect(picked == ["a"] && table.model.openID == "a")
  }

  @Test func aClipThatDisappearsWhileItPlaysIsStopped() {
    let table = Table(three())
    table.model.mode = .loop
    table.press()
    _ = table.rig.take()
    // The list no longer holds the clip that the caller still names.
    table.model.show([ClipSection(title: nil, clips: [clip("z", ms: 500)])], open: "a")
    #expect(
      table.rig.take().filter { $0.contains(" stop ") } == ["motor stop a", "sound stop a.wav"])
    #expect(table.model.clip?.id == "z" && table.model.playing == nil)
  }

  @Test(arguments: [500, 30000])
  func anEditThatTakesTheHapticsAwayLeavesTheButtonAtRest(_ ms: Int) {
    let table = Table([clip("a", ms: ms)])
    table.press()
    table.release()
    table.model.show([ClipSection(title: nil, clips: [clip("a", ms: 0)])], open: "a")
    table.press()
    table.release()
    #expect(table.model.playing == nil && table.model.elapsed(.play) == nil)
    #expect(table.model.halted == nil)
  }

  enum Remade: CaseIterable { case otherClip, otherMode, editedLength }

  @Test(arguments: Remade.allCases)
  func stepsStayWhereTheGripShowsThem(_ remade: Remade) {
    let table = Table(three())
    table.model.mode = .scroll
    table.press()
    table.model.turn(15, finger: 1)
    table.release()
    switch remade {
    case .otherClip: table.model.open("b")
    case .otherMode:
      table.model.mode = .hold
      table.press()
      table.release()
      table.model.mode = .scroll
    case .editedLength:
      table.model.show([ClipSection(title: nil, clips: [clip("a", ms: 900)])], open: "a")
    }
    table.rig.advance(5000)
    _ = table.rig.take()
    table.press()
    table.model.turn(14, finger: 1)
    #expect(table.rig.take() == [] && table.model.gripDeg == 119)
    table.model.turn(1, finger: 1)
    #expect(table.rig.take().contains { $0.hasPrefix("motor play") })
  }

  @Test func aSecondFingerLeavesTheSquare() {
    let table = Table(three())
    table.press()
    table.release()
    table.press()
    table.model.send(.press(finger: 2))
    table.model.send(.release(finger: 2))
    #expect(table.model.halted == .play)
    table.release()
    #expect(table.model.halted == nil)
  }

  @Test func theButtonSpeaksTheLengthWithoutTheCounter() {
    let table = Table([clip("a", ms: 30000)])
    table.press()
    table.rig.advance(10000)
    #expect(String(localized: table.model.spokenLength) == "30.0 s")
  }

  @Test func asDesignedLeavesTheSimplerPhoneOut() {
    let table = Table([clip("a", ms: 2000)])
    func played(_ voice: PlayModel.Voice) -> [String] {
      _ = table.rig.take()
      table.press(voice)
      table.release(voice)
      let calls = table.rig.take().filter { $0.hasPrefix("motor play") }
      table.rig.advance(3000)
      return calls
    }
    table.model.pick(.budget)
    #expect(played(.designed) == ["motor play a"])
    #expect(played(.simpler) == ["motor play a simpler"])
    var settings = Simpler.preset(.budget, for: .ahap)
    settings.range = FrequencyRange(40, 50)
    table.model.change(settings)
    #expect(played(.designed) == ["motor play a"])
    #expect(played(.simpler) == ["motor play a simpler"])
  }

  @Test func theRingIsDrawnAsItPlays() {
    let table = Table([clip("a", ms: 2000)])
    var loud = three()[0]
    loud.shape.emphasis = [.init(ms: 0, amplitude: 1, frequency: 1)]
    table.model.show([ClipSection(title: nil, clips: [loud])], open: "a")
    #expect(table.model.ring(.play, of: table.model.clip).dots.count == 1)
    table.model.pick(.budget)
    #expect(table.model.ring(.play, of: table.model.clip).dots.isEmpty)
    #expect(table.model.ring(.designed, of: table.model.clip).dots.count == 1)
  }
}

/// The frequency range's track, 100 points between its two ends.
struct TrackTests {
  private final class Heard {
    var changes: [(range: FrequencyRange, done: Bool)] = []
  }

  private func track(_ heard: Heard) -> Track.Surface {
    let track = Track.Surface(frame: CGRect(x: 0, y: 0, width: 128, height: 48))
    track.inset = 14
    track.range = FrequencyRange(20, 80)
    track.change = { heard.changes.append(($0, $1)) }
    return track
  }

  @Test func theNearerHandleFollowsAndIsHandedOverAtTheEnd() {
    let heard = Heard()
    let track = track(heard)
    track.drag(.began, from: 34, to: 44)
    track.drag(.changed, from: 34, to: 54)
    track.drag(.ended, from: 34, to: 64)
    #expect(heard.changes.map(\.range) == [30, 40, 50].map { FrequencyRange($0, 80) })
    #expect(heard.changes.map(\.done) == [false, false, true])
  }

  @Test func aCancelPutsTheRangeBackAndTheNextDragPicksItsOwnHandle() {
    let heard = Heard()
    let track = track(heard)
    track.drag(.began, from: 34, to: 64)
    track.drag(.cancelled, from: 34, to: 64)
    #expect(heard.changes.last?.range == FrequencyRange(20, 80))
    #expect(heard.changes.last?.done == true)
    track.drag(.began, from: 94, to: 84)
    #expect(heard.changes.last?.range == FrequencyRange(20, 70))
  }
}
