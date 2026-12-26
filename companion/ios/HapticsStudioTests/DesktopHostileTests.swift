/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import SocketIO
import Testing

@testable import HapticsStudio

/// Takes a connection and never answers. A refused one drops the message that is on its way.
private enum SilentServer {
  static let computer: Computer = {
    let server = socket(AF_INET, SOCK_STREAM, 0)
    var address = sockaddr_in()
    address.sin_family = sa_family_t(AF_INET)
    address.sin_addr.s_addr = inet_addr("127.0.0.1")
    var length = socklen_t(MemoryLayout<sockaddr_in>.size)
    let isUp = withUnsafeMutablePointer(to: &address) {
      $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
        bind(server, $0, length) == 0 && listen(server, 128) == 0
          && getsockname(server, $0, &length) == 0
      }
    }
    precondition(isUp, "no port to listen on")
    return Computer(name: "a", host: "127.0.0.1", port: Int(UInt16(bigEndian: address.sin_port)))
  }()
}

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
    rig.answerSound("a")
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
    #expect(desktop.clips[id]?.sound != nil)
    let sound = desktop.clips[id]?.sound
    #expect(sound?.deletingLastPathComponent().standardized.path() == rig.folder.path() + "/")
  }

  @Test func aSoundThatIsNoSoundLeavesTheHapticsAndIsNamed() {
    rig.connect(["a"])
    rig.answer("a", sound: Data("not a sound".utf8))
    let clip = desktop.clips["a"]
    #expect(clip?.ahap != nil)
    #expect(clip?.sound == nil)
    #expect(rig.cachedFiles == [])
    #expect(desktop.loading("a") == .failed)
  }

  @Test func soundsDoNotFillThePhone() {
    let cache = ClipCache(folder: rig.folder, limit: 10)
    let first = cache.store(Data("RIFF".utf8) + Data([1]), current: nil)
    #expect(first != nil)
    #expect(cache.store(Data(count: 6), current: nil) == nil)
    // A replacement makes room for itself.
    #expect(cache.store(Data(count: 10), current: first) != nil)
  }

  @Test func aRenderingWhosePartsAreTooLargeTogetherIsNotRead() {
    let half = #"{"Version":1,"Pattern":[]}"# + String(repeating: " ", count: Limits.rendering / 2)
    let ahap = ["continuous": half, "transients": half]
    #expect(Message.read("get_ahap", ["clipId": "a", "ahap": ahap]) == nil)
  }

  /// Through the library's own reader: what it cannot read must not reach it.
  @Test(arguments: [
    #"51-["get_audio_binary",{"audio":{"_placeholder":true,"num":9}}]"#,
    #"51-["get_audio_binary",{"audio":{"_placeholder":true,"num":-1}}]"#,
    #"51-["get_audio_binary",{"audio":{"_placeholder":true,"num":"0"}}]"#,
    #"51-["get_audio_binary",[{"_placeholder":true}]]"#,
    "51-", "50-", "2", "2[]", "20", "212", "012", "0", "4", "3[]", "2\u{1F600}[", "",
  ])
  func aDamagedMessageDoesNotEndTheApp(message: String) async throws {
    let link = SocketLink(to: SilentServer.computer, params: [:])
    var events: [String] = []
    link.onEvent = {
      if case .message(let name, _) = $0 { events.append(name) }
    }
    link.open()
    let manager = try #require(link.manager)
    manager.parseEngineMessage(#"0{"sid":"a"}"#)
    manager.parseEngineMessage(message)
    manager.parseEngineBinaryData(Data([1]))
    manager.parseEngineMessage(#"2["project_close",{}]"#)
    try await Hosted.until("the message after it") { events.contains("project_close") }
    // The library reports its own events beside the desktop's.
    #expect(
      events.filter { ["project_close", "get_audio_binary"].contains($0) } == ["project_close"])
    link.close()
  }

  @Test func aWholeMessageWithBytesArrives() async throws {
    let link = SocketLink(to: SilentServer.computer, params: [:])
    var sound: Data?
    link.onEvent = {
      if case .message(_, let payload) = $0 {
        sound = (payload as? [String: Any])?["audio"] as? Data
      }
    }
    link.open()
    let manager = try #require(link.manager)
    manager.parseEngineMessage(#"0{"sid":"a"}"#)
    manager.parseEngineMessage(
      #"51-["get_audio_binary",{"audio":{"_placeholder":true,"num":0},"clipId":"a"}]"#)
    manager.parseEngineBinaryData(Data([1, 2]))
    try await Hosted.until("the sound") { sound != nil }
    #expect(sound == Data([1, 2]))
    link.close()
  }

  @Test func thousandsOfClipsAreCutAndAskedForAFewAtATime() {
    let ids = (0..<20_000).map { "clip-\($0)" }
    rig.connect(ids)
    #expect(desktop.project?.clips.count == Limits.clips)
    #expect(rig.link.take().count == 1 + 3 * Timing.clipsAtOnce)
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
