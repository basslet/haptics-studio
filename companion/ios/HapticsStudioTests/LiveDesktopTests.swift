/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import CoreHaptics
import Foundation
import Testing

@testable import HapticsStudio

private nonisolated let environment = ProcessInfo.processInfo.environment
private nonisolated let desktopPort = Int(environment["DESKTOP_PORT"] ?? "")
private nonisolated let olderPort = Int(environment["OLDER_PORT"] ?? "")

private final class NoFinder: Finder {
  var onFound: ((Computer) -> Void)?
  func start() {}
  func stop() {}
}

/// A phone of its own, with the app's socket and clock.
private func phone() -> Desktop {
  let defaults = UserDefaults(suiteName: UUID().uuidString)!
  return Desktop(
    finder: NoFinder(),
    cache: ClipCache(folder: URL.temporaryDirectory.appending(path: UUID().uuidString)),
    makeLink: { SocketLink(to: $0, params: Desktop.params(defaults)) },
    refusal: { _, answer in answer(false) })
}

private func until(
  _ what: String, seconds: Double = 60, _ condition: () async throws -> Bool
) async throws {
  let end = Date.now.addingTimeInterval(seconds)
  while try await !condition() {
    try #require(Date.now < end, "waited for \(what)")
    try await Task.sleep(for: .milliseconds(50))
  }
}

/// A command of the test desktop.
@discardableResult
private func command(_ path: String, _ body: [String: Any] = [:], port: Int) async throws
  -> [String: Any]
{
  var request = URLRequest(url: URL(string: "http://127.0.0.1:\(port + 1)/\(path)")!)
  if path != "state" {
    request.httpMethod = "POST"
    request.httpBody = try JSONSerialization.data(withJSONObject: body)
  }
  let (data, response) = try await URLSession.shared.data(for: request)
  try #require((response as? HTTPURLResponse)?.statusCode == 200)
  return try JSONSerialization.jsonObject(with: data) as? [String: Any] ?? [:]
}

private func pair(_ desktop: Desktop, _ address: String, code: String = "1234") async throws {
  try desktop.connect(address: address)
  try await until("the code") {
    if case .codeAsked = desktop.state { return true }
    return false
  }
  desktop.send(code: code)
}

/// Against `scripts/test_desktop.js`; `test_desktop.sh` starts it and runs these.
@Suite(.serialized)
struct LiveDesktopTests {
  private let all = ["with-sound", "without-sound", "without-haptics", "trimmed", "short", "long"]

  @Test(.enabled(if: desktopPort != nil))
  func pairsAfterAWrongCodeAndReceivesEveryClip() async throws {
    let port = desktopPort!
    let desktop = phone()
    // A name without dots, which plain connections are allowed to reach.
    try await pair(desktop, "localhost:\(port)", code: "0000")
    try await until("the refusal") {
      if case .codeWrong = desktop.state { return true }
      return false
    }
    desktop.send(code: "1234")
    try await until("all clips") { desktop.clips.count == all.count }
    #expect(desktop.state.isConnected && desktop.project?.name == "Test desktop")
    // Typed as "localhost"; the desktop says what the computer is called.
    #expect(desktop.paired?.name != "localhost" && desktop.paired?.host == "localhost")
    let sound = EngineSound()
    for id in all where id != "without-haptics" {
      let clip = try #require(desktop.clips[id])
      for ahap in [clip.ahap, clip.withoutEmphasis] {
        let ahap = try #require(ahap, "\(id)")
        _ = try HapticMotor.pattern(ahap.continuous)
        _ = try ahap.transients.map(HapticMotor.pattern)
      }
      #expect(clip.withoutEmphasis?.transients == nil)
      let readable = clip.sound.flatMap { sound.prepare($0, trimAt: clip.trimAt) } != nil
      #expect(readable == (id != "without-sound"), "\(id)")
    }
    #expect(desktop.clips["without-haptics"]?.shape.lengthMs == 0)
    #expect(desktop.clips["trimmed"]?.trimAt == 1)
    #expect(desktop.clips["trimmed"]?.shape.lengthMs == 1000)
    #expect(desktop.clips["short"]?.shape.lengthMs == 50)
    #expect(desktop.clips["long"]?.shape.lengthMs == 30000)
    // `test_desktop.sh` pads this sound to the size of a long clip's.
    let long = try #require(desktop.clips["long"]?.sound)
    #expect(try long.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0 > 100_000_000)
    // Known from now on: no code.
    desktop.disconnect()
    #expect(desktop.clips.isEmpty)
    try desktop.connect(address: "127.0.0.1:\(port)")
    try await until("the clips again") { desktop.clips.count == all.count }
    desktop.disconnect()
  }

  @Test(.enabled(if: desktopPort != nil))
  func twoPhonesFollowPickEditAndTrim() async throws {
    let port = desktopPort!
    let (one, two) = (phone(), phone())
    for desktop in [one, two] {
      try await pair(desktop, "127.0.0.1:\(port)")
      try await until("all clips") { desktop.clips.count == all.count }
    }
    try await command("select", ["clipId": "short"], port: port)
    try await until("both to follow") { one.openID == "short" && two.openID == "short" }

    one.pick("long")
    one.pick("with-sound")
    #expect(one.openID == "with-sound")
    try await until("the other phone") { two.openID == "with-sound" }
    try await Task.sleep(for: .seconds(1))
    #expect(one.openID == "with-sound" && two.openID == "with-sound")
    #expect(try await command("state", port: port)["currentClipId"] as? String == "with-sound")

    let before = try #require(one.clips["with-sound"])
    try await command("edit", ["amplitude": 0.7], port: port)
    try await until("the edit on both") {
      [one, two].allSatisfy { $0.clips["with-sound"]?.shape != before.shape }
    }
    #expect(one.clips["with-sound"]?.ahap != before.ahap)
    #expect(one.lastChange?.clipID == "with-sound")

    try await command("trim", ["trimAt": 0.5], port: port)
    try await until("the trim on both") {
      [one, two].allSatisfy { $0.clips["with-sound"]?.shape.lengthMs == 500 }
    }
    #expect(two.clips["with-sound"]?.trimAt == 0.5)
    try await command("trim", ["trimAt": NSNull()], port: port)
    try await until("the trim gone") { two.clips["with-sound"]?.shape.lengthMs == 1000 }
    one.disconnect()
    two.disconnect()
  }

  @Test(.enabled(if: desktopPort != nil))
  func aServerThatStopsIsFoundAgain() async throws {
    let port = desktopPort!
    let desktop = phone()
    try await pair(desktop, "127.0.0.1:\(port)")
    try await until("all clips") { desktop.clips.count == all.count }
    try await command("stop", port: port)
    try await until("the loss") {
      if case .lost = desktop.state { return true }
      return false
    }
    #expect(desktop.clips.count == all.count)
    try await Task.sleep(for: .seconds(4))
    try await command("start", port: port)
    try await until("the connection", seconds: 40) { desktop.state.isConnected }
    let before = try #require(desktop.clips["with-sound"])
    try await command("select", ["clipId": "with-sound"], port: port)
    try await command("edit", ["amplitude": 0.3], port: port)
    try await until("an edit") { desktop.clips["with-sound"]?.shape != before.shape }
    desktop.disconnect()
  }

  @Test(.enabled(if: olderPort != nil))
  func anOlderDesktopIsNamedAndItsClipsArrive() async throws {
    let port = olderPort!
    let desktop = phone()
    try await pair(desktop, "127.0.0.1:\(port)")
    try await until("all clips", seconds: 90) { desktop.clips.count == all.count }
    guard case .older = desktop.state else {
      Issue.record("not older: \(desktop.state)")
      return
    }
    #expect(desktop.paired?.name == "127.0.0.1", "it says no name")
    #expect(desktop.clips["with-sound"]?.ahap != nil)
    #expect(desktop.clips["without-haptics"]?.shape.lengthMs == 0)
    desktop.pick("short")
    try await until("the pick") {
      try await command("state", port: port)["currentClipId"] as? String == "short"
    }
    desktop.disconnect()
  }

  @Test(.enabled(if: desktopPort != nil))
  func aPortNobodyListensOnIsUnreachable() async throws {
    // The app's own network code: the finder, the socket and the question to the system.
    let desktop = Desktop.live(defaults: UserDefaults(suiteName: UUID().uuidString)!)
    try desktop.connect(address: "127.0.0.1:19128")
    try await until("the answer") {
      if case .unreachable = desktop.state { return true }
      return false
    }
  }
}
