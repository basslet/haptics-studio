/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import AVFoundation
import Foundation
import Testing

@testable import HapticsStudio

/// The desktop is not trusted.
struct DesktopHostileTests {
  private let rig = DesktopRig()
  private var desktop: Desktop { rig.desktop }

  @Test(arguments: [
    "current_project", "current_clip", "get_clip", "clip_update", "get_ahap",
    "get_audio_binary", "auth_request",
  ])
  func wrongTypesDoNoHarm(event: String) {
    rig.connect(["a"])
    let wrong: [Any?] = [
      nil, 7, "text", [1, 2], NSNull(),
      ["clipId": 7, "clips": "no", "id": [String](), "currentClipId": 1],
      ["clipId": "a", "haptic": 5, "ahap": "x", "audio": "x", "id": "p", "clips": 1],
      ["clipId": "a", "haptic": "{", "ahap": ["continuous": "[[[["], "status": 1],
    ]
    for payload in wrong {
      rig.emit(event, payload)
    }
    #expect(desktop.state == .connected(DesktopRig.computer))
    #expect(desktop.project?.clips.map(\.id) == ["a"])
    #expect(desktop.clips.isEmpty)
  }

  private func clipMessage(_ haptic: String) -> Message? {
    Message.read("get_clip", ["clipId": "a", "haptic": haptic])
  }

  private func haptic(_ time: String) -> String {
    #"{"signals":{"continuous":{"envelopes":{"amplitude":[{"time":\#(time),"amplitude":1}]}}}}"#
  }

  @Test func impossibleNumbersMakeAnEmptyClipOrNone() {
    #expect(clipMessage(haptic("1e999")) == nil)
    guard case .clip(_, let data?) = clipMessage(haptic("4000")) else {
      Issue.record("read")
      return
    }
    #expect(data.shape.lengthMs == 0)
  }

  @Test func aHugeClipOrRenderingIsNotRead() {
    let padding = String(repeating: " ", count: Limits.haptic)
    #expect(clipMessage(haptic("1") + padding) == nil)
    let huge = #"{"Version":1,"Pattern":[]}"# + String(repeating: " ", count: Limits.rendering)
    #expect(Message.read("get_ahap", ["clipId": "a", "ahap": ["continuous": huge]]) == nil)
  }

  private func rendering(_ event: String) -> Any {
    ["clipId": "a", "ahap": ["continuous": #"{"Version":1,"Pattern":[\#(event)]}"#]]
  }

  private func event(time: Double, duration: Double) -> String {
    #"""
    {"Event":{"EventType":"HapticContinuous","Time":\#(time),"EventDuration":\#(duration),
    "EventParameters":[]}}
    """#
  }

  @Test(arguments: [(-1.0, 1.0), (0.0, -1.0), (0.0, 1.002), (0.9, 0.2), (0.0, 4000)])
  func aRenderingThatDoesNotFitItsClipIsNotPlayed(time: Double, duration: Double) {
    rig.connect(["a"])
    rig.emit("get_clip", DesktopRig.reply("clip", ["clipId": "a"]))
    rig.emit("get_ahap", rendering(event(time: time, duration: duration)))
    rig.emit("get_ahap", DesktopRig.reply("ahapPlain", ["clipId": "a"]))
    rig.emit("get_audio_binary", ["clipId": "a", "audio": NSNull()])
    #expect(desktop.clips["a"] == nil)
  }

  @Test func aRenderingAFewMicrosecondsLongerFits() {
    rig.connect(["a"])
    rig.emit("get_clip", DesktopRig.reply("clip", ["clipId": "a"]))
    rig.emit("get_ahap", rendering(event(time: 0, duration: 1.000042)))
    rig.emit("get_ahap", DesktopRig.reply("ahapPlain", ["clipId": "a"]))
    rig.emit("get_audio_binary", ["clipId": "a", "audio": NSNull()])
    #expect(desktop.clips["a"] != nil)
  }

  @Test func theClipsTheAppCarriesPassTheSameChecks() throws {
    let library = try ClipLibrary()
    for clip in library.demos + library.lessons {
      let ahap = try #require(clip.ahap)
      let json = { (pattern: Ahap.Pattern) in
        String(decoding: try! JSONEncoder().encode(pattern), as: UTF8.self)
      }
      var fields: [String: Any] = ["continuous": json(ahap.continuous)]
      fields["transients"] = ahap.transients.map(json)
      guard
        case .rendering(_, let rendering?, _) = Message.read(
          "get_ahap", ["clipId": clip.id, "ahap": fields])
      else {
        Issue.record("\(clip.id) is not read")
        continue
      }
      let last = try #require(clip.shape.amplitude.last).ms
      #expect(rendering.end * 1000 <= last + 0.5, "\(clip.id)")
    }
  }

  @Test(arguments: ["../../escape", "/etc/passwd", "a/b/..", ".."])
  func aClipIdWithPathPartsStaysInTheCache(id: String) {
    rig.connect([id])
    rig.answer(id)
    let sound = desktop.clips[id]?.sound
    #expect(sound?.deletingLastPathComponent().standardized.path() == rig.folder.path() + "/")
  }

  // No audio engine here: `EngineSoundTests` shows it takes such a file for no sound.
  @Test func aSoundThatIsNoSoundLeavesTheHaptics() throws {
    rig.connect(["a"])
    rig.answer("a", sound: Data("not a sound".utf8))
    let clip = desktop.clips["a"]
    #expect(clip?.ahap != nil)
    let sound = try #require(clip?.sound)
    #expect(throws: (any Error).self) { try AVAudioFile(forReading: sound) }
  }

  @Test func soundsDoNotFillThePhone() {
    let cache = ClipCache(folder: rig.folder, limit: 10)
    let first = cache.store(DesktopRig.sound(), current: nil)
    #expect(first != nil)
    #expect(cache.store(Data(count: 6), current: nil) == nil)
    // A replacement makes room for itself.
    #expect(cache.store(Data(count: 10), current: first) != nil)
  }

  @Test func thousandsOfClipsAreCutAndAskedForAFewAtATime() {
    let ids = (0..<20_000).map { "clip-\($0)" }
    rig.connect(ids)
    #expect(desktop.project?.clips.count == Limits.clips)
    #expect(rig.link.take().count == 1 + 4 * Timing.clipsAtOnce)
  }

  @Test func aListThatRepeatsAClipHoldsItOnce() {
    rig.connect(["a", "a"])
    #expect(desktop.project?.clips.map(\.id) == ["a"])
  }

  @Test func nothingIsTakenBeforeThePhoneIsLetIn() {
    desktop.connect(to: DesktopRig.computer)
    rig.emit("auth_required")
    rig.emit("current_project", DesktopRig.project(["a"]))
    rig.emit("auth_request", ["status": "error"])
    #expect(desktop.project == nil)
    #expect(desktop.state == .codeWrong(DesktopRig.computer))
  }
}
