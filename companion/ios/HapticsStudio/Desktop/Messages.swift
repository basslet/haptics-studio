/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// One message of the desktop, checked. See "Data Over the Wire" in `companion/README.md`.
nonisolated enum Message: Sendable {
  /// A clip as `get_clip` and `clip_update` carry it.
  struct ClipData: Equatable, Sendable {
    var shape: Shape
    /// Seconds.
    var trimAt: Double?
    var lastUpdate: Double
    /// `false` when the desktop has no sound file for the clip.
    var hasSound: Bool
    /// Of the sound file; an older desktop names none.
    var soundVersion: String?
  }

  struct Rendering: Equatable, Sendable {
    var ahap: Ahap
    var bytes: Int
    /// Seconds up to the end of its last event.
    var end: Double
  }

  struct Entry: Equatable, Sendable {
    var id, name: String
    var lastUpdate: Double
  }

  struct Group: Equatable, Sendable {
    /// `nil` for a clip that stands alone.
    var name: String?
    var clips: [String]
  }

  struct ProjectData: Equatable, Sendable {
    var id, name, currentClipID: String
    /// In the order of the list.
    var clips: [Entry]
    var groups: [Group]
    var isOlder: Bool
    /// What the computer calls itself; empty when the desktop does not say.
    var computerName: String
  }

  case authRequired
  case authGranted
  case authResult(ok: Bool)
  case project(ProjectData)
  /// The reply to `get_clip`; `nil` for a clip without haptics.
  case clip(id: String, ClipData?)
  case clipUpdate(id: String, ClipData?)
  /// `nil` when the desktop could not render the clip or it has no haptics.
  case rendering(id: String, Rendering?, plain: Bool)
  case sound(id: String, Data?)
  case currentClip(String)
  case projectClose
  case testPattern

  /// `nil` for what is damaged or means nothing here: it counts as never having come.
  static func read(_ event: String, _ payload: Any?) -> Message? {
    let fields = payload as? [String: Any] ?? [:]
    switch event {
    case "auth_required": return .authRequired
    case "auth_granted": return .authGranted
    case "auth_request": return .authResult(ok: fields["status"] as? String == "ok")
    case "current_project": return project(fields)
    case "project_close": return .projectClose
    case "play_test_pattern": return .testPattern
    case "current_clip": return text(fields["currentClipId"]).map { .currentClip($0) }
    default:
      guard let id = text(fields["clipId"]) else { return nil }
      return clipMessage(event, id, fields)
    }
  }

  private static func clipMessage(_ event: String, _ id: String, _ fields: [String: Any])
    -> Message?
  {
    switch event {
    case "get_clip", "clip_update":
      let data: ClipData?
      if fields["haptic"] is NSNull {
        data = nil
      } else if let read = clipData(fields) {
        data = read
      } else {
        return nil
      }
      return event == "get_clip" ? .clip(id: id, data) : .clipUpdate(id: id, data)
    case "get_ahap":
      let plain = fields["emphasis"] as? Bool == false
      if fields["ahap"] is NSNull { return .rendering(id: id, nil, plain: plain) }
      return rendering(fields["ahap"]).map { .rendering(id: id, $0, plain: plain) }
    case "get_audio_binary":
      let data = fields["audio"] as? Data
      return data != nil || fields["audio"] is NSNull ? .sound(id: id, data) : nil
    default:
      return nil
    }
  }

  private static func text(_ value: Any?) -> String? {
    guard let text = value as? String, !text.isEmpty, text.utf8.count <= Limits.text else {
      return nil
    }
    return text
  }

  private static func number(_ value: Any?) -> Double? {
    (value as? Double).flatMap { $0.isFinite ? $0 : nil }
  }

  private static func decode<T: Decodable>(_ type: T.Type, _ value: Any?, limit: Int) -> T? {
    guard let json = value as? String, json.utf8.count <= limit else { return nil }
    return try? JSONDecoder().decode(type, from: Data(json.utf8))
  }

  private static func clipData(_ fields: [String: Any]) -> ClipData? {
    guard let haptic = decode(Haptic.self, fields["haptic"], limit: Limits.haptic) else {
      return nil
    }
    let trimAt = number(fields["trimAt"]).flatMap { $0 > 0 ? $0 : nil }
    let audio = fields["audio"] as? [String: Any]
    return ClipData(
      shape: Shape(haptic: haptic, trimAt: trimAt), trimAt: trimAt,
      lastUpdate: number(fields["lastUpdate"]) ?? 0,
      hasSound: audio?["exists"] as? Bool != false, soundVersion: text(audio?["version"]))
  }

  // shortcut: read on the main thread, about 0.3 s for an edit of a clip of 10 minutes; move it
  // off that thread if a press is felt to wait.
  private static func rendering(_ value: Any?) -> Rendering? {
    guard let fields = value as? [String: Any],
      let continuous = decode(Ahap.Pattern.self, fields["continuous"], limit: Limits.rendering)
    else { return nil }
    var ahap = Ahap(continuous: continuous)
    var bytes = (fields["continuous"] as? String)?.utf8.count ?? 0
    if let json = fields["transients"] as? String {
      // The limit is for both parts together.
      let left = Limits.rendering - bytes
      guard let transients = decode(Ahap.Pattern.self, json, limit: left) else {
        return nil
      }
      ahap.transients = transients
      bytes += json.utf8.count
    }
    return end(of: ahap).map { Rendering(ahap: ahap, bytes: bytes, end: $0) }
  }

  /// Where the last event ends; a curve point after it moves nothing. `nil` when a number is not
  /// finite, or a time is negative or past an hour.
  private static func end(of ahap: Ahap) -> Double? {
    var end = 0.0
    for item in ahap.continuous.items + (ahap.transients?.items ?? []) {
      var times: [Double] = []
      var values: [Double] = []
      if let curve = item.curve {
        times = [curve.time] + curve.points.map { curve.time + $0.time }
        values = curve.points.map(\.value)
      }
      if let event = item.event {
        let last = event.time + (event.duration ?? 0)
        times += [event.time, last]
        values += event.parameters.map(\.value) + [event.duration ?? 0]
        end = max(end, last)
      }
      guard times.allSatisfy({ $0 >= 0 && $0 <= 3600 }), values.allSatisfy(\.isFinite),
        (item.event?.duration ?? 0) >= 0
      else { return nil }
    }
    return end
  }

  private static func project(_ fields: [String: Any]) -> Message? {
    guard let list = fields["clips"] as? [Any] else { return nil }
    var entries: [String: Entry] = [:]
    var order: [String] = []
    for case let clip as [String: Any] in list where entries.count < Limits.clips {
      guard let clipID = text(clip["clipId"]), entries[clipID] == nil else { continue }
      order.append(clipID)
      entries[clipID] = Entry(
        id: clipID, name: text(clip["name"]) ?? "", lastUpdate: number(clip["lastUpdate"]) ?? 0)
    }
    let groups = groups(fields["groups"], order: order)
    return .project(
      ProjectData(
        id: text(fields["id"]) ?? "", name: text(fields["name"]) ?? "",
        currentClipID: text(fields["currentClipId"]) ?? "",
        clips: groups.flatMap(\.clips).compactMap { entries[$0] }, groups: groups,
        isOlder: (number(fields["protocol"]) ?? 0) < 2,
        computerName: text(fields["hostname"]) ?? ""))
  }

  /// Every clip in one group, once; a clip no group names stands alone at the end.
  private static func groups(_ value: Any?, order: [String]) -> [Group] {
    var left = Set(order)
    var groups: [Group] = []
    for case let group as [String: Any] in (value as? [Any] ?? []).prefix(Limits.clips) {
      let clips = (group["clips"] as? [Any] ?? []).compactMap { $0 as? String }
        .filter { left.remove($0) != nil }
      if clips.isEmpty { continue }
      let isFolder = group["isFolder"] as? Bool == true
      groups.append(Group(name: isFolder ? text(group["name"]) : nil, clips: clips))
    }
    return groups + order.filter(left.contains).map { Group(name: nil, clips: [$0]) }
  }
}
