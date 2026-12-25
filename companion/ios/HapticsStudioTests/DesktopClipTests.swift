/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

/// Every row of the message table, and when a clip can be pressed.
struct DesktopClipTests {
  private let rig = DesktopRig()
  private var desktop: Desktop { rig.desktop }

  private func asks(_ id: String) -> [String] {
    ["get_clip \(id)", "get_ahap \(id)", "get_ahap \(id) plain"]
  }

  @Test func theProjectArrivesWithItsGroups() {
    desktop.connect(to: DesktopRig.computer)
    rig.emit("auth_granted")
    rig.emit("current_project", DesktopRig.reply("project"))
    #expect(desktop.project?.name == "Test desktop")
    #expect(
      desktop.project?.clips.map(\.id) == [
        "with-sound", "without-sound", "without-haptics", "trimmed", "short", "long",
      ])
    #expect(desktop.project?.groups.map(\.name) == ["Cases", "Lengths"])
    #expect(desktop.openID == "with-sound")
  }

  @Test func theOpenClipAndItsNeighboursComeFirst() {
    rig.connect(["a", "b", "c", "d", "e"], current: "c")
    #expect(rig.link.take() == ["current_project"] + asks("c") + asks("d") + asks("b"))
    rig.answerHaptics("c")
    // The open clip's sound at once, the others after all haptics, one at a time.
    #expect(rig.link.take() == asks("a") + ["get_audio c"])
    for id in ["d", "b", "a"] { rig.answerHaptics(id) }
    #expect(rig.link.take() == asks("e"))
    rig.answerHaptics("e")
    #expect(rig.link.take() == [])
    rig.answerSound("c")
    #expect(rig.link.take() == ["get_audio d"])
  }

  @Test func aClipCanBePressedOnlyWithAllFourPieces() {
    rig.connect(["a"])
    rig.answerHaptics("a")
    #expect(desktop.clips["a"] == nil)
    rig.answerSound("a")
    let clip = desktop.clips["a"]
    #expect(clip?.name == "Name a")
    #expect(clip?.shape.lengthMs == 1000)
    #expect(clip?.ahap != clip?.withoutEmphasis)
    #expect(clip?.withoutEmphasis?.transients == nil)
    #expect(clip?.sound?.pathExtension == "wav")
    #expect(rig.changed.count == 1)
    #expect(desktop.lastChange == nil)
  }

  @Test func aClipWithoutSoundAndOneWithoutHaptics() {
    rig.connect(["a", "b"])
    _ = rig.link.take()
    rig.answer("a", sound: nil)
    // Without a file there is nothing to ask for.
    #expect(rig.link.take() == [])
    #expect(desktop.clips["a"]?.sound == nil)
    #expect(desktop.clips["a"]?.ahap != nil)
    rig.emit("get_clip", DesktopRig.reply("clipWithoutHaptics", ["clipId": "b"]))
    #expect(desktop.clips["b"]?.shape.lengthMs == 0)
    #expect(desktop.clips["b"]?.ahap == nil)
    // Its other replies change nothing.
    rig.emit("get_ahap", DesktopRig.reply("ahapWithoutHaptics", ["clipId": "b"]))
    rig.emit("get_audio_binary", DesktopRig.reply("soundNone", ["clipId": "b"]))
    #expect(rig.changed.map(\.id) == ["a", "b"])
  }

  @Test func aTrimmedClipCutsItsSound() {
    rig.connect(["trimmed"])
    rig.emit("get_clip", DesktopRig.reply("clipTrimmed"))
    rig.emit("get_ahap", DesktopRig.reply("ahapTrimmed"))
    rig.emit("get_ahap", DesktopRig.reply("ahapPlain", ["clipId": "trimmed"]))
    rig.answerSound("trimmed")
    #expect(desktop.clips["trimmed"]?.trimAt == 1)
    #expect(desktop.clips["trimmed"]?.shape.lengthMs == 1000)
  }

  @Test func eachPieceIsAskedForOnceAndAgainOnlyWhenItNeverComes() {
    rig.connect(["a"])
    #expect(rig.link.take() == ["current_project"] + asks("a"))
    rig.emit("get_clip", DesktopRig.reply("clip", ["clipId": "a"]))
    rig.emit("current_project", DesktopRig.project(["a"]))
    #expect(rig.link.take() == [])
    rig.advance(Timing.replyMs)
    #expect(rig.link.take() == Array(asks("a").dropFirst()))
    #expect(desktop.loading("a") == .loading)
    rig.advance(10 * Timing.replyMs)
    #expect(rig.link.take() == Array(asks("a").dropFirst()))
    #expect(desktop.clips["a"] == nil)
    #expect(desktop.loading("a") == .failed)
  }

  @Test func aRenderingThatFailsCountsAsOneThatNeverCame() {
    rig.connect(["a"])
    rig.emit("get_clip", DesktopRig.reply("clip", ["clipId": "a"]))
    rig.emit("get_ahap", ["clipId": "a", "ahap": NSNull()])
    rig.emit("get_ahap", DesktopRig.reply("ahapPlain", ["clipId": "a"]))
    _ = rig.link.take()
    #expect(desktop.clips["a"] == nil)
    rig.advance(Timing.replyMs)
    #expect(rig.link.take() == ["get_ahap a"])
    rig.emit("get_ahap", DesktopRig.reply("ahap", ["clipId": "a"]))
    rig.answerSound("a")
    #expect(desktop.clips["a"] != nil)
  }

  @Test func anEditReplacesHapticsAndSoundTogether() {
    rig.connect(["short"])
    rig.answer("short")
    let old = desktop.clips["short"]!
    _ = rig.link.take()
    rig.advance(1000)
    rig.emit("clip_update", DesktopRig.reply("update"))
    // The haptics came with the message.
    #expect(rig.link.take() == Array(asks("short").dropFirst()))
    #expect(desktop.clips["short"] == old)
    rig.emit("get_ahap", DesktopRig.reply("ahap50", ["clipId": "short"]))
    rig.emit("get_ahap", DesktopRig.reply("ahap50plain", ["clipId": "short"]))
    #expect(rig.link.take() == ["get_audio short"])
    #expect(desktop.clips["short"] == old)
    #expect(desktop.lastChange == nil)
    rig.answerSound("short", DesktopRig.sound(2))
    let new = desktop.clips["short"]!
    #expect(new.shape.lengthMs == 50)
    #expect(new.sound != old.sound)
    #expect(rig.cachedFiles == [new.sound!.lastPathComponent])
    #expect(desktop.lastChange?.clipID == "short")
    #expect(desktop.lastChange?.at == Date(timeIntervalSince1970: 1))
  }

  @Test func anEditOfTheSoundAloneReplacesTheClipAndAnUnchangedOneDoesNot() {
    rig.connect(["a"])
    rig.answer("a")
    let old = desktop.clips["a"]!
    rig.update("a")
    rig.answer("a")
    // A moved marker: the desktop announces it, and nothing that plays differs.
    #expect(desktop.clips["a"] == old)
    #expect(desktop.lastChange == nil)
    rig.update("a", sound: DesktopRig.sound(2))
    rig.answer("a", sound: DesktopRig.sound(2))
    #expect(desktop.clips["a"]?.sound != old.sound)
    #expect(desktop.clips["a"]?.shape == old.shape)
    #expect(desktop.lastChange?.clipID == "a")
  }

  @Test func anEditOfTheHapticsAloneAsksForNoSound() {
    rig.connect(["a"])
    rig.answer("a")
    let old = desktop.clips["a"]!
    _ = rig.link.take()
    rig.update("a", clip: "update")
    rig.emit("get_ahap", DesktopRig.reply("ahap50", ["clipId": "a"]))
    rig.emit("get_ahap", DesktopRig.reply("ahap50plain", ["clipId": "a"]))
    #expect(rig.link.take() == ["get_ahap a", "get_ahap a plain"])
    #expect(desktop.clips["a"]?.shape.lengthMs == 50)
    #expect(desktop.clips["a"]?.sound == old.sound)
    #expect(desktop.lastChange?.clipID == "a")
  }

  @Test func aSoundThatChangesWhileItIsOnItsWayIsAskedForAgain() {
    rig.connect(["a"])
    rig.answerHaptics("a")
    _ = rig.link.take()
    rig.update("a", sound: DesktopRig.sound(2))
    rig.answerHaptics("a", sound: DesktopRig.sound(2))
    // Still the answer to the first request.
    rig.answerSound("a", DesktopRig.sound(1))
    #expect(desktop.clips["a"] == nil)
    #expect(rig.link.take() == ["get_ahap a", "get_ahap a plain", "get_audio a"])
    rig.answerSound("a", DesktopRig.sound(2))
    let sound = desktop.clips["a"]?.sound
    #expect(sound.flatMap { try? Data(contentsOf: $0) } == DesktopRig.sound(2))
  }

  @Test func aLongSoundIsAskedForOnceAndHoldsNothingElseBack() {
    rig.connect(["a", "b", "c"])
    rig.answerHaptics("a")
    rig.answerHaptics("b", sound: nil)
    rig.answerHaptics("c")
    #expect(rig.link.take().last == "get_audio a")
    #expect(desktop.clips["b"] != nil)
    rig.advance(40_000)
    #expect(rig.link.take() == [])
    rig.answerSound("a")
    #expect(rig.link.take() == ["get_audio c"])
    #expect(desktop.clips["a"]?.sound != nil)
  }

  @Test func theSoundOfTheOpenClipDoesNotWaitForTheOtherClips() {
    rig.connect(["a", "b", "c", "d", "e", "f"], current: "c")
    _ = rig.link.take()
    rig.answerHaptics("c")
    #expect(rig.link.take().contains("get_audio c"))
    rig.answerSound("c")
    #expect(desktop.clips.keys.sorted() == ["c"])
    // The other sounds still come after the haptics of all.
    rig.answerHaptics("b")
    #expect(!rig.link.take().contains("get_audio b"))
  }

  @Test func aSoundThatEndsTheConnectionGoesBehindTheOthersAndIsGivenUpInTheEnd() {
    let reconnect = { [rig] in
      rig.close()
      rig.desktop.wake()
      rig.emit("auth_granted")
      rig.emit("current_project", DesktopRig.project(["a", "b"]))
      _ = rig.link.take()
    }
    rig.connect(["a", "b"])
    rig.answerHaptics("a")
    rig.answerHaptics("b")
    #expect(rig.link.take().contains("get_audio a"))

    reconnect()
    rig.answerHaptics("a")
    #expect(!rig.link.take().contains("get_audio a"))
    rig.answerHaptics("b")
    #expect(rig.link.take() == ["get_audio b"])
    rig.answerSound("b")
    #expect(desktop.loading("b") == .loaded)
    for _ in 1..<Timing.tries {
      #expect(rig.link.take().contains("get_audio a"))
      reconnect()
      rig.answerHaptics("a")
    }
    // Asked again and again, it would keep the connection from staying up.
    #expect(!rig.link.take().contains("get_audio a"))
    #expect(desktop.loading("a") == .failed)
    #expect(desktop.clips["a"]?.ahap != nil)

    // Another sound has its own tries.
    let shorter = DesktopRig.sound(2)
    rig.update("a", sound: shorter)
    rig.answerHaptics("a", sound: shorter)
    #expect(rig.link.take().contains("get_audio a"))
    rig.answerSound("a", shorter)
    #expect(desktop.loading("a") == .loaded)
  }

  @Test func aSoundThatArrivesHasAllItsTriesAgain() {
    // An older desktop names no version, so every sound of the clip looks the same.
    let clip = ["clipId": "a", "audio": ["exists": true]] as [String: Any]
    let answer = { [rig] in
      rig.emit("get_clip", DesktopRig.reply("clip", clip))
      rig.emit("get_ahap", DesktopRig.reply("olderAhap", ["clipId": "a"]))
    }
    for edit in 1...Timing.tries + 1 {
      if edit == 1 { rig.connect(["a"], older: true) }
      rig.emit(
        "current_project",
        DesktopRig.project(["a"], lastUpdate: ["a": 10.0 * Double(edit)], older: true))
      answer()
      #expect(rig.link.take().contains("get_audio a"), "edit \(edit)")
      rig.close()
      desktop.wake()
      rig.emit("auth_granted")
      rig.emit(
        "current_project",
        DesktopRig.project(["a"], lastUpdate: ["a": 10.0 * Double(edit)], older: true))
      answer()
      rig.answerSound("a")
      #expect(desktop.loading("a") == .loaded, "edit \(edit)")
    }
  }

  @Test func whatWaitsBehindASoundIsNotGivenUp() {
    rig.connect(["a", "b"])
    rig.answerHaptics("a")
    rig.answerHaptics("b")
    rig.update("b", clip: "update")
    _ = rig.link.take()
    rig.advance(100_000)
    #expect(rig.link.take() == [])
    #expect(desktop.loading("b") == .loading)
    rig.answerSound("a")
    rig.emit("get_ahap", DesktopRig.reply("ahap50", ["clipId": "b"]))
    rig.emit("get_ahap", DesktopRig.reply("ahap50plain", ["clipId": "b"]))
    rig.answerSound("b")
    #expect(desktop.clips["b"]?.shape.lengthMs == 50)
  }

  @Test func aSoundThatNeverComesLeavesTheHapticsAndIsNamed() {
    rig.connect(["a"])
    rig.answerHaptics("a")
    _ = rig.link.take()
    rig.advance(Timing.tries * Timing.soundMs)
    #expect(rig.link.take() == ["get_audio a", "get_audio a"])
    #expect(desktop.clips["a"]?.ahap != nil)
    #expect(desktop.clips["a"]?.sound == nil)
    #expect(desktop.loading("a") == .failed)
  }

  @Test func whatIsLoadedCanBeToldApart() {
    rig.connect(["a", "b", "c"])
    rig.answerHaptics("a")
    rig.answerHaptics("b", sound: nil)
    rig.answerHaptics("c")
    rig.answerSound("a")
    #expect(desktop.loading("a") == .loaded)
    #expect(desktop.loading("b") == .noSound)
    #expect(desktop.loading("c") == .loading)
  }

  @Test func aRepeatedPieceDoesNotPostponeAMissingOne() {
    rig.connect(["a"])
    rig.emit("get_ahap", DesktopRig.reply("ahap", ["clipId": "a"]))
    _ = rig.link.take()
    rig.advance(Timing.replyMs - 1000)
    rig.emit("get_ahap", DesktopRig.reply("ahap", ["clipId": "a"]))
    rig.advance(1000)
    #expect(rig.link.take() == ["get_clip a", "get_ahap a plain"])
  }

  @Test func announcedEditsAndPicksStayWithinAFewClipsAtOnce() {
    let ids = (0..<60).map { "clip-\($0)" }
    rig.connect(ids)
    for id in ids.dropFirst(3).prefix(30) { rig.update(id) }
    for id in ids.suffix(20) { desktop.pick(id) }
    let asked = rig.link.take().filter { $0.hasPrefix("get_") }.map { $0.split(separator: " ")[1] }
    #expect(Set(asked).count == Timing.clipsAtOnce + 1)
  }

  @Test func anEditWhileTheClipIsOnItsWayAsksOnlyForWhatHadCome() {
    rig.connect(["a"])
    rig.emit("get_ahap", DesktopRig.reply("ahap", ["clipId": "a"]))
    _ = rig.link.take()
    rig.update("a")
    #expect(rig.link.take() == ["get_ahap a"])
  }

  @Test func anEditEndsTheRunningPlayAsItBegan() {
    let sound = Rig()
    let player = sound.player
    desktop.onClip = { player.update($0) }
    rig.connect(["a"])
    rig.answer("a")
    player.open(desktop.clips["a"]!)
    player.perform(.start, repeats: true)
    _ = sound.take()
    rig.update("a", sound: DesktopRig.sound(2))
    rig.answer("a", sound: DesktopRig.sound(2))
    #expect(!sound.take().contains { $0.contains("stop") })
    player.perform(.start, repeats: true)
    let newName = desktop.clips["a"]!.sound!.lastPathComponent
    #expect(sound.take().contains("sound play \(newName) every 1000"))
  }

  @Test func afterAReconnectOnlyWhatChangedIsFetchedAgain() {
    rig.connect(["a", "b"])
    rig.answer("a", "b")
    _ = rig.link.take()
    rig.close()
    desktop.wake()
    rig.emit("auth_granted")
    rig.emit("current_project", DesktopRig.project(["a", "b"], lastUpdate: ["b": 2]))
    #expect(rig.link.take() == ["current_project"] + asks("b"))
    #expect(desktop.clips["b"] != nil)
    rig.answer("b", sound: DesktopRig.sound(2))
    #expect(rig.changed.map(\.id) == ["a", "b", "b"])
    // Only an edit the desktop announces is the last change.
    #expect(desktop.lastChange == nil)
  }

  @Test func aClipGivenUpIsAskedForAgainAfterAReconnect() {
    rig.connect(["a"])
    rig.advance(10 * Timing.replyMs)
    rig.close()
    desktop.wake()
    rig.emit("auth_granted")
    rig.emit("current_project", DesktopRig.project(["a"]))
    #expect(rig.link.take() == ["current_project"] + asks("a"))
  }

  @Test func deletedClipsAndOtherProjectsLeaveNothing() {
    rig.connect(["a", "b"])
    rig.answer("a", "b")
    rig.emit("current_project", DesktopRig.project(["b"]))
    #expect(Array(desktop.clips.keys) == ["b"])
    #expect(rig.cachedFiles.count == 1)
    rig.emit("current_project", DesktopRig.project(["c"], id: "another"))
    #expect(desktop.clips.isEmpty)
    #expect(rig.cachedFiles == [])
    rig.emit("project_close", [String: Any]())
    #expect(desktop.project == nil)
    #expect(desktop.openID == nil)
    #expect(desktop.state == .connected(DesktopRig.computer))
  }

  @Test func followsTheDesktopAndPicksOnIt() {
    rig.connect(["a", "b", "c"])
    _ = rig.link.take()
    rig.emit("current_clip", ["currentClipId": "c"])
    #expect(desktop.openID == "c")
    desktop.pick("b")
    #expect(desktop.openID == "b")
    #expect(rig.link.take().last == "set_current_clip b")
  }

  @Test func quickPicksDoNotJumpBackWhenTheyComeBack() {
    rig.connect(["a", "b", "c"])
    desktop.pick("b")
    desktop.pick("c")
    rig.emit("current_clip", ["currentClipId": "b"])
    #expect(desktop.openID == "c")
    rig.emit("current_clip", ["currentClipId": "c"])
    #expect(desktop.openID == "c")
    rig.emit("current_clip", ["currentClipId": "a"])
    #expect(desktop.openID == "a")
  }

  @Test func aPickThatNeverComesBackIsForgotten() {
    rig.connect(["a", "b"])
    desktop.pick("b")
    rig.advance(Timing.pickMs)
    rig.emit("current_clip", ["currentClipId": "a"])
    #expect(desktop.openID == "a")
  }

  @Test func aChoiceMadeWhileAPickIsOnItsWayIsFollowedWhenNoEchoComes() {
    rig.connect(["a", "b", "c"])
    // Deleted on the desktop a moment ago: no echo comes.
    desktop.pick("b")
    rig.emit("current_clip", ["currentClipId": "c"])
    #expect(desktop.openID == "b")
    rig.advance(Timing.pickMs)
    #expect(desktop.openID == "c")
  }

  @Test func aPassedOverChoiceIsForgottenOnceThePickIsBack() {
    rig.connect(["a", "b", "c"])
    desktop.pick("b")
    rig.emit("current_clip", ["currentClipId": "c"])
    rig.emit("current_clip", ["currentClipId": "b"])
    rig.advance(Timing.pickMs)
    #expect(desktop.openID == "b")
  }

  @Test func aDesktopThatWasUpdatedIsFetchedAgain() {
    rig.connect(["a"], older: true)
    rig.answerHaptics("a")
    rig.answerSound("a")
    #expect(desktop.clips["a"] != nil)
    rig.close()
    desktop.wake()
    rig.emit("auth_granted")
    _ = rig.link.take()
    rig.emit("current_project", DesktopRig.project(["a"]))
    #expect(desktop.clips["a"] == nil)
    #expect(rig.link.take() == asks("a"))
  }

  @Test func theDesktopsTestPatternIsPassedOn() {
    var buzzes = 0
    desktop.onTestPattern = { buzzes += 1 }
    rig.connect(["a"])
    rig.emit("play_test_pattern", [String: Any]())
    #expect(buzzes == 1)
  }

  @Test func repliesForOtherAppsAreIgnored() {
    rig.connect(["a"])
    rig.emit("get_android", ["clipId": "a", "data": ["amplitudes": [1], "timings": [1]]])
    rig.emit("get_audio", ["clipId": "a", "audio": "data:audio/wav;base64,UklGRg=="])
    rig.emit("metadata", ["version": "1"])
    #expect(desktop.clips.isEmpty)
  }

  @Test func anOlderDesktopIsAskedForOneRenderingAndNotWaitedForEver() {
    rig.connect(["a", "empty"], older: true)
    #expect(
      rig.link.take() == [
        "current_project", "get_clip a", "get_ahap a", "get_clip empty", "get_ahap empty",
      ])
    rig.emit("get_clip", DesktopRig.reply("clip", ["clipId": "a"]))
    rig.emit("get_ahap", DesktopRig.reply("olderAhap", ["clipId": "a"]))
    // What it says for a clip without haptics names no clip, and `get_ahap` says nothing.
    rig.emit("get_clip", DesktopRig.reply("olderClipEmpty"))
    #expect(rig.link.take() == ["get_audio a"])
    rig.advance(Timing.replyMs)
    #expect(rig.link.take() == ["get_clip empty", "get_ahap empty", "get_audio a"])
    // It leaves requests unanswered, a sound's too: the short wait stays.
    rig.advance(Timing.replyMs)
    #expect(rig.link.take().contains("get_audio a"))
    rig.answerSound("a", nil)
    #expect(desktop.clips["a"]?.withoutEmphasis == desktop.clips["a"]?.ahap)
    #expect(desktop.clips["a"]?.ahap != nil)
    rig.advance(Timing.tries * Timing.replyMs)
    #expect(desktop.clips["empty"]?.shape.lengthMs == 0)
    _ = rig.link.take()
    rig.advance(600_000)
    #expect(rig.link.take() == [])
  }
}
