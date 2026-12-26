/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

@testable import HapticsStudio

/// A recorded connection.
final class FakeLink: Link {
  var onEvent: ((LinkEvent) -> Void)?
  private(set) var sent: [(event: String, fields: [String: Any]?)] = []
  private(set) var isOpen = false

  func open() { isOpen = true }
  func close() { isOpen = false }
  func send(_ event: String, _ fields: [String: Any]?) { sent.append((event, fields)) }

  /// What was sent since the last time, as "get_ahap kick plain".
  func take() -> [String] {
    defer { sent = [] }
    return sent.map { message in
      var words = [message.event]
      if let id = message.fields?["clipId"] as? String { words.append(id) }
      if message.fields?["emphasis"] as? Bool == false { words.append("plain") }
      if let code = message.fields?["authCode"] as? String { words.append(code) }
      return words.joined(separator: " ")
    }
  }
}

/// `Desktop` with a recorded socket, a finder and a clock the test moves. The replies are
/// those the test desktop sent, from `desktop-replies.json`.
final class DesktopRig: Finder {
  static let computer = Computer(name: "studio", host: "studio", port: 9999)

  var onFound: ((Computer) -> Void)?
  private(set) var isLooking = false
  private(set) var starts = 0
  private(set) var links: [FakeLink] = []
  private(set) var changed: [RenderedClip] = []
  var isRefused = false
  /// Set before the first use of `desktop`.
  var cacheLimit = Limits.cachedSounds
  let folder = URL.temporaryDirectory.appending(path: "desktop-\(UUID().uuidString)")
  private var now = 0
  private var timers: [(at: Int, run: @MainActor () -> Void)] = []
  private(set) lazy var desktop = makeDesktop()

  var link: FakeLink { links[links.count - 1] }
  /// Set before the first use of `desktop`; `nil` keeps nothing.
  var memory: UserDefaults?

  /// A timer of what stands beside `Desktop`, on the same clock.
  func after(_ ms: Int, _ then: @escaping @MainActor () -> Void) { timers.append((now + ms, then)) }

  private func makeDesktop() -> Desktop {
    let desktop = Desktop(
      finder: self, cache: ClipCache(folder: folder, limit: cacheLimit),
      makeLink: { [unowned self] _ in
        links.append(FakeLink())
        return link
      },
      refusal: { [unowned self] _, answer in answer(isRefused) },
      wait: { [unowned self] ms, then in timers.append((now + ms, then)) },
      now: { [unowned self] in Date(timeIntervalSince1970: Double(now) / 1000) },
      memory: PairedComputer(defaults: memory))
    desktop.onClip = { [unowned self] in changed.append($0) }
    return desktop
  }

  func start() {
    isLooking = true
    starts += 1
  }
  func stop() { isLooking = false }

  func advance(_ ms: Int) {
    let end = now + ms
    while let next = timers.filter({ $0.at <= end }).min(by: { $0.at < $1.at }) {
      timers.remove(at: timers.firstIndex { $0.at == next.at }!)
      now = next.at
      next.run()
    }
    now = end
  }

  func emit(_ event: String, _ payload: Any? = nil) {
    link.onEvent?(.message(event, payload))
  }

  func close() { link.onEvent?(.closed) }

  static let replies: [String: [String: Any]] = {
    let url = Bundle(for: DesktopRig.self).url(
      forResource: "desktop-replies", withExtension: "json")!
    let object = try! JSONSerialization.jsonObject(with: Data(contentsOf: url))
    return object as! [String: [String: Any]]
  }()

  /// A captured reply, with some fields changed.
  static func reply(_ name: String, _ changes: [String: Any] = [:]) -> [String: Any] {
    replies[name]!.merging(changes) { $1 }
  }

  /// `current_project` with these clips, in one folder.
  static func project(
    _ ids: [String], current: String? = nil, lastUpdate: [String: Double] = [:],
    id: String = "test-desktop", older: Bool = false
  ) -> [String: Any] {
    var project = reply(older ? "olderProject" : "project")
    project["id"] = id
    project["clips"] = ids.map {
      ["clipId": $0, "name": "Name \($0)", "lastUpdate": lastUpdate[$0] ?? 1, "mime": ""]
    }
    project["groups"] = [["id": "g", "name": "Cases", "isFolder": true, "clips": ids]]
    project["currentClipId"] = current ?? ids.first ?? ""
    return project
  }

  /// Connected, with the project of `ids` received.
  func connect(_ ids: [String], current: String? = nil, older: Bool = false) {
    desktop.connect(to: Self.computer)
    emit("auth_granted")
    emit("current_project", Self.project(ids, current: current, older: older))
  }

  /// A short sound an engine can read, mono at 8 kHz; `mark` tells one from another.
  static func sound(_ mark: UInt8 = 1, frames: Int = 80) -> Data {
    var data = Data()
    func add(_ text: String) { data.append(contentsOf: text.utf8) }
    func add<T: FixedWidthInteger>(_ value: T) {
      withUnsafeBytes(of: value.littleEndian) { data.append(contentsOf: $0) }
    }
    add("RIFF")
    add(UInt32(36 + frames * 2))
    add("WAVEfmt ")
    add(UInt32(16))
    add(UInt16(1))
    add(UInt16(1))
    add(UInt32(8000))
    add(UInt32(16000))
    add(UInt16(2))
    add(UInt16(16))
    add("data")
    add(UInt32(frames * 2))
    for _ in 0..<frames { add(Int16(mark)) }
    return data
  }

  /// The `audio` of a clip reply: the desktop names a version of the file, or none is there.
  static func audio(_ sound: Data?) -> [String: Any] {
    guard let sound else { return ["name": "Sound", "exists": false] }
    return ["name": "Sound", "exists": true, "version": "\(sound.count)-\(sound.hashValue)"]
  }

  /// `clip_update` of a clip that has `sound`.
  func update(_ id: String, clip: String = "clip", sound: Data? = sound()) {
    emit("clip_update", Self.reply(clip, ["clipId": id, "audio": Self.audio(sound)]))
  }

  /// The haptics and both renderings.
  func answerHaptics(_ id: String, clip: String = "clip", sound: Data? = sound()) {
    emit("get_clip", Self.reply(clip, ["clipId": id, "audio": Self.audio(sound)]))
    emit("get_ahap", Self.reply("ahap", ["clipId": id]))
    emit("get_ahap", Self.reply("ahapPlain", ["clipId": id]))
  }

  func answerSound(_ id: String, _ sound: Data? = sound()) {
    emit("get_audio_binary", ["clipId": id, "audio": sound.map { $0 as Any } ?? NSNull()])
  }

  /// Everything of these clips, the sounds after all haptics as the app asks for them.
  func answer(_ ids: String..., clip: String = "clip", sound: Data? = sound()) {
    for id in ids { answerHaptics(id, clip: clip, sound: sound) }
    if let sound { for id in ids { answerSound(id, sound) } }
  }

  var cachedFiles: [String] {
    (try? FileManager.default.contentsOfDirectory(atPath: folder.path())) ?? []
  }
}
