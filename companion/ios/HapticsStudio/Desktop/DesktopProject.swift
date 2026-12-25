/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// The project, its clips, and which one is open.
extension Desktop {
  func take(_ message: Message, from computer: Computer) {
    switch message {
    case .project(let project):
      received(older: project.isOlder, from: computer)
      take(project)
    case .clip(let id, let data):
      fetcher.receive(clip: data, of: id)
    case .clipUpdate(let id, let data):
      if project?.clips.contains(where: { $0.id == id }) == true { fetcher.updated(id, data) }
    case .rendering(let id, let rendering, let plain):
      fetcher.receive(rendering: rendering, of: id, plain: plain)
    case .sound(let id, let data):
      fetcher.receive(sound: data, of: id)
    case .currentClip(let id):
      follow(id)
    case .projectClose:
      removeProject()
    case .testPattern:
      onTestPattern?()
    case .authRequired, .authGranted, .authResult:
      break
    }
  }

  /// Opens a clip here and on the desktop.
  func pick(_ id: String) {
    guard project?.clips.contains(where: { $0.id == id }) == true else { return }
    openID = id
    if state.isConnected {
      picks.append(id)
      link?.send("set_current_clip", ["clipId": id])
      pickNumber += 1
      let number = pickNumber
      wait(Timing.pickMs) { [weak self] in
        if let self, number == pickNumber { picks = [] }
      }
    }
    fetcher.fill()
  }

  /// The desktop's choice. While picks of this phone are on their way it is older than they
  /// are, or one of them coming back.
  private func follow(_ id: String) {
    if !picks.isEmpty {
      if picks.first == id { picks.removeFirst() }
      return
    }
    guard project?.clips.contains(where: { $0.id == id }) == true, openID != id else { return }
    openID = id
    fetcher.fill()
  }

  private func take(_ new: Message.ProjectData) {
    if new.id != project?.id { removeProject() }
    project = new
    fetcher.isOlder = new.isOlder
    let ids = Set(new.clips.map(\.id))
    fetcher.keep(ids)
    for id in clips.keys where !ids.contains(id) { remove(id) }
    for entry in new.clips {
      if let clip = clips[entry.id], clip.name != entry.name {
        clips[entry.id]?.name = entry.name
      }
      fetcher.want(entry.id, lastUpdate: entry.lastUpdate)
    }
    follow(new.currentClipID)
    if let openID, !ids.contains(openID) { self.openID = nil }
    fetcher.fill()
  }

  /// The open clip, its neighbours, then the rest.
  func interest() -> [String] {
    let ids = project?.clips.map(\.id) ?? []
    guard let openID, let open = ids.firstIndex(of: openID) else { return ids }
    let near = [open, (open + 1) % ids.count, (open + ids.count - 1) % ids.count].map { ids[$0] }
    return near + ids.filter { !near.contains($0) }
  }

  /// Haptics and sound of a clip change here together.
  func hold(_ fetched: Fetcher.Fetched) {
    guard let entry = project?.clips.first(where: { $0.id == fetched.id }) else { return }
    let weight = (fetched.ahap?.bytes ?? 0) + (fetched.plain?.bytes ?? 0)
    let others = weights.values.reduce(0, +) - (weights[entry.id] ?? 0)
    guard others + weight <= Limits.renderings else { return }
    let old = clips[entry.id]
    let clip = RenderedClip(
      id: entry.id, name: entry.name,
      shape: fetched.data?.shape ?? Shape(lengthMs: 0, amplitude: [], frequency: [], emphasis: []),
      ahap: fetched.ahap?.ahap, withoutEmphasis: fetched.plain?.ahap,
      sound: fetched.sound.flatMap { cache.store($0, current: old?.sound) },
      trimAt: fetched.data?.trimAt)
    weights[entry.id] = weight
    guard clip != old else { return }
    clips[entry.id] = clip
    onClip?(clip)
    // Only now: the player reads the new file, and a running play holds the old one open.
    if let gone = old?.sound, gone != clip.sound { cache.remove(gone) }
    if fetched.isUpdate {
      lastChange = Change(clipID: clip.id, name: clip.name, at: now())
    }
  }

  private func remove(_ id: String) {
    if let sound = clips.removeValue(forKey: id)?.sound { cache.remove(sound) }
    weights[id] = nil
    if lastChange?.clipID == id { lastChange = nil }
  }

  func removeProject() {
    project = nil
    clips = [:]
    weights = [:]
    openID = nil
    lastChange = nil
    picks = []
    fetcher.forget()
    cache.clear()
  }
}
