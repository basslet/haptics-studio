/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

struct PlayerTests {
  private let start = ["motor play kick", "sound play kick.wav"]
  private let stop = ["motor stop kick", "sound stop kick.wav"]

  @Test(arguments: [(haptics: 2000, sound: 500), (haptics: 500, sound: 2000)])
  func endedWaitsForBoth(haptics: Int, sound: Int) {
    let screen = Screen(.oneshot, clip("kick", ms: haptics), soundMs: sound)
    screen.press()
    screen.rig.advance(1999)
    #expect(screen.ended == 0)
    screen.rig.advance(1)
    #expect(screen.ended == 1)
  }

  @Test func untilBothAreOverAReleaseStopsBoth() {
    let screen = Screen(.hold, clip("kick", ms: 500), soundMs: 2000)
    screen.press()
    screen.rig.advance(1000)
    _ = screen.rig.take()
    screen.release()
    #expect(screen.rig.take() == stop)
  }

  @Test func aStoppedPlayNeverEnds() {
    let screen = Screen(.hold, clip("kick", ms: 500))
    screen.press()
    screen.release()
    screen.rig.advance(5000)
    #expect(screen.ended == 0)
  }

  @Test func aCutOffPlayNeverEndsAlsoWhenItsCallbackComesLate() {
    let screen = Screen(.oneshot, clip("kick", ms: 500), soundMs: 5000)
    screen.press()
    screen.release()
    screen.rig.advance(400)
    screen.press()
    // The old play's sound reports after the new start, and its haptics' time passes.
    screen.rig.soundDone[0]()
    screen.rig.advance(200)
    #expect(screen.ended == 0)
    // The new play still needs its own sound: haptics alone do not end it.
    screen.rig.advance(1000)
    #expect(screen.ended == 0)
    screen.rig.soundDone[1]()
    #expect(screen.ended == 1)
  }

  @Test func theSoundEndsAtTheTrim() {
    let screen = Screen(.oneshot, clip("kick", ms: 700, trimAt: 0.7))
    #expect(screen.rig.trims == [0.7])
  }

  @Test func onlyTheOpenClipAndItsNeighboursAreReady() {
    let rig = Rig()
    let (kick, gear, rain) = (clip("kick", ms: 9), clip("gear", ms: 9), clip("rain", ms: 9))
    rig.player.open(kick, neighbours: [gear])
    #expect(
      rig.prepared == ["motor kick", "sound kick.wav", "motor gear", "sound gear.wav"])
    rig.player.open(gear, neighbours: [kick, rain])
    #expect(rig.prepared.suffix(2) == ["motor rain", "sound rain.wav"])
    #expect(rig.prepared.count == 6)
    rig.player.open(rain)
    rig.player.open(kick)
    #expect(rig.prepared.count == 8)
    #expect(rig.take() == [], "getting ready plays nothing")
  }

  @Test func freshEnginesGetThePlayersOfTheClipsThatAreReady() {
    let rig = Rig()
    rig.player.open(clip("kick", ms: 9), neighbours: [clip("gear", ms: 9)])
    rig.onRenewed?()
    #expect(rig.take().sorted() == ["motor warm gear", "motor warm kick"])
  }

  @Test(arguments: [PlayMode.oneshot, .loop])
  func anEditReplacesBothAndARunningPlayEndsAsItBegan(mode: PlayMode) {
    let screen = Screen(mode, clip("kick", ms: 500))
    screen.press()
    _ = screen.rig.take()
    var edit = clip("kick", ms: 500, sound: "edit.wav")
    edit.ahap?.continuous.items[0].event?.type = "edit"
    screen.rig.player.update(edit)
    #expect(screen.rig.take() == [])
    screen.send(.leave)
    #expect(screen.rig.take() == stop)
    screen.release()
    screen.press()
    let repeats = mode == .loop
    #expect(
      screen.rig.take() == [
        "motor play edit\(repeats ? " repeating" : "")",
        "sound play edit.wav\(repeats ? " every 500" : "")",
      ])
  }

  @Test func anEditOfOnlyTheSoundFileIsReadAgain() {
    let screen = Screen(.oneshot, clip("kick", ms: 500))
    screen.rig.player.update(clip("kick", ms: 500))
    #expect(screen.rig.prepared.filter { $0 == "sound kick.wav" }.count == 2)
    #expect(screen.rig.prepared.filter { $0 == "motor kick" }.count == 2)
  }

  @Test func aSimplerPhonePlaysTheRenderingThatSuitsIt() throws {
    let demo = try #require(try ClipLibrary().demos.first { $0.id == "kick" })
    let rig = Rig()
    rig.player.open(demo)
    var settings = Simpler.preset(.midRange, for: .ahap)
    rig.player.simpler = settings
    let designed = try #require(demo.ahap)
    #expect(rig.ahaps.last == Simpler.apply(settings, to: designed))
    settings.emphasis = false
    rig.player.simpler = settings
    let without = try #require(demo.withoutEmphasis)
    #expect(rig.ahaps.last == Simpler.apply(settings, to: without))
    rig.player.simpler = nil
    #expect(rig.ahaps.last == demo.ahap)
    #expect(rig.prepared.filter { $0.hasPrefix("sound") }.count == 1, "the sound stays")
  }

  @Test func aDeviceWithoutHapticsPlaysTheSound() {
    let screen = Screen(.oneshot, clip("kick", ms: 500))
    screen.rig.isAvailable = false
    screen.rig.player.update(clip("kick", ms: 500))
    #expect(!screen.rig.player.hasHaptics)
    screen.press()
    #expect(screen.rig.take() == ["sound play kick.wav"])
    screen.rig.advance(500)
    #expect(screen.ended == 1)
  }

  @Test func aSoundThatCannotBeReadLeavesTheHaptics() {
    let screen = Screen(.oneshot, clip("gear", ms: 500))
    screen.rig.unreadable = ["kick.wav"]
    screen.rig.player.open(clip("kick", ms: 500))
    #expect(!screen.rig.player.hasSound)
    screen.press()
    #expect(screen.rig.take() == ["motor play kick"])
    screen.rig.advance(500)
    #expect(screen.ended == 1)
  }

  @Test func aClipWithoutSoundPlaysItsHaptics() {
    let screen = Screen(.oneshot, clip("kick", ms: 500, sound: nil))
    #expect(!screen.rig.player.hasSound)
    screen.press()
    #expect(screen.rig.take() == ["motor play kick"])
    screen.rig.advance(500)
    #expect(screen.ended == 1)
  }

  @Test func aSoundThatCannotStartDoesNotHoldUpTheEnd() {
    let screen = Screen(.oneshot, clip("kick", ms: 500))
    screen.rig.soundStarts = false
    screen.press()
    screen.rig.advance(500)
    #expect(screen.ended == 1)
    #expect(screen.rig.player.hasSound)
  }

  @Test func aClipWithoutHapticsDoesNothing() {
    let screen = Screen(.oneshot, clip("kick", ms: 0))
    screen.press()
    screen.release()
    screen.rig.player.perform(.start, repeats: false)
    screen.rig.advance(5000)
    #expect(screen.rig.take() == [])
    #expect(screen.ended == 0)
  }

  @Test func nothingIsOpenNothingPlays() {
    let rig = Rig()
    rig.player.perform(.start, repeats: false)
    rig.player.perform(.stop, repeats: false)
    #expect(rig.take() == [])
  }

  @Test func aClipOfTenMinutesPlaysToItsEnd() {
    let screen = Screen(.oneshot, clip("kick", ms: 600_000), soundMs: 600_000)
    screen.press()
    screen.release()
    screen.rig.advance(599_999)
    #expect(screen.ended == 0)
    screen.rig.advance(1)
    #expect(screen.ended == 1)
  }

  @Test(arguments: ["a call or unplugged headphones", "the engine stopped or reset"])
  func anInterruptionStopsAndTheNextPressWorks(cause: String) {
    let screen = Screen(.oneshot, clip("kick", ms: 2000))
    screen.press()
    screen.release()
    _ = screen.rig.take()
    if cause.hasPrefix("a call") { screen.rig.onInterrupted?() } else { screen.rig.onStopped?() }
    #expect(screen.rig.take() == stop, "\(cause)")
    screen.rig.advance(5000)
    #expect(screen.ended == 0, "\(cause)")
    // A one-shot this long would stop on a press if it still counted as playing.
    screen.press()
    #expect(screen.rig.take() == start, "\(cause)")
  }

  @Test func anInterruptionWithNothingPlayingIsNotReported() {
    let rig = Rig()
    var cuts = 0
    rig.player.onCut = { cuts += 1 }
    rig.player.open(clip("kick", ms: 500))
    rig.onInterrupted?()
    rig.onStopped?()
    #expect(cuts == 0)
  }

  @Test func theVolumeAtZeroAndItsChangesAreReported() {
    let rig = Rig()
    rig.isVolumeZero = true
    #expect(rig.player.isVolumeZero)
    rig.isVolumeZero = false
    rig.onVolumeChange?()
    #expect(!rig.player.isVolumeZero)
    rig.isVolumeZero = true
    rig.onVolumeChange?()
    #expect(rig.player.isVolumeZero)
  }
}
