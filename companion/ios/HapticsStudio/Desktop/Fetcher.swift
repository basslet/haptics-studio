/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// Gets the pieces of each clip: its haptics, both renderings and its sound. It asks for each
/// once, and again when no reply comes.
final class Fetcher {
  /// A clip with everything on the phone.
  struct Fetched {
    var id: String
    /// `nil` for a clip without haptics.
    var data: Message.ClipData?
    var ahap, plain: Message.Rendering?
    var sound: Data?
    var lastUpdate: Double
    /// Whether the desktop announced a change.
    var isUpdate: Bool
  }

  private enum Piece { case clip, ahap, plain, sound }

  private struct Job {
    var lastUpdate: Double
    var isUpdate = false
    /// Outer `nil`: not here yet.
    var data: Message.ClipData??
    var ahap, plain: Message.Rendering?
    var sound: Data??
    /// Asked for and not answered.
    var asked: Set<Piece> = []
    var tries = 0
    var timer = 0
  }

  /// The older desktop knows no rendering without emphasis.
  var isOlder = false
  var send: (String, [String: Any]) -> Void = { _, _ in }
  /// The ids in the order of interest: the open clip first.
  var order: () -> [String] = { [] }
  var onFetched: (Fetched) -> Void = { _ in }

  private let wait: Player.Wait
  private var queued: [String: Job] = [:]
  private var active: [String: Job] = [:]
  /// `lastUpdate` of what is here, or was given up.
  private var held: [String: Double] = [:]
  private var failed: Set<String> = []
  private var timers = 0

  init(wait: @escaping Player.Wait) {
    self.wait = wait
  }

  /// Fetches the clip unless the phone holds it as of `lastUpdate`.
  func want(_ id: String, lastUpdate: Double) {
    if let job = active[id] {
      if job.lastUpdate != lastUpdate { change(id) { $0.lastUpdate = lastUpdate } }
    } else if held[id] != lastUpdate {
      queued[id] = Job(lastUpdate: lastUpdate)
    }
  }

  /// The desktop announced a change: what is here of the clip is out of date.
  func updated(_ id: String, _ data: Message.ClipData?) {
    if active[id] == nil {
      active[id] = queued.removeValue(forKey: id) ?? Job(lastUpdate: 0)
    }
    change(id) {
      $0.isUpdate = true
      $0.lastUpdate = data?.lastUpdate ?? $0.lastUpdate
      $0.data = .some(data)
    }
  }

  func fill() {
    let ids = order()
    for (index, id) in ids.enumerated() where queued[id] != nil {
      // The open clip does not wait for a free place.
      guard active.count < Timing.clipsAtOnce || index == 0 else { break }
      active[id] = queued.removeValue(forKey: id)
      ask(id)
    }
  }

  func receive(clip data: Message.ClipData?, of id: String) {
    arrived(id, .clip) { $0.data = .some(data) }
  }

  func receive(rendering: Message.Rendering?, of id: String, plain: Bool) {
    // A rendering that failed counts as one that never came.
    guard let rendering else { return }
    arrived(id, plain ? .plain : .ahap) {
      if plain { $0.plain = rendering } else { $0.ahap = rendering }
    }
  }

  func receive(sound: Data?, of id: String) {
    arrived(id, .sound) { $0.sound = .some(sound) }
  }

  /// Drops the clips the project no longer has.
  func keep(_ ids: Set<String>) {
    queued = queued.filter { ids.contains($0.key) }
    active = active.filter { ids.contains($0.key) }
    held = held.filter { ids.contains($0.key) }
  }

  /// The connection is gone: nothing asked for will come.
  func reset() {
    queued = [:]
    active = [:]
    for id in failed { held[id] = nil }
    failed = []
  }

  func forget() {
    reset()
    held = [:]
  }

  private func change(_ id: String, _ apply: (inout Job) -> Void) {
    guard var job = active[id] else { return }
    job.data = nil
    job.ahap = nil
    job.plain = nil
    job.sound = nil
    job.tries = 0
    apply(&job)
    active[id] = job
    // What is still asked for was not rendered yet, so it will show the change.
    ask(id)
    finish(id)
  }

  private func arrived(_ id: String, _ piece: Piece, _ store: (inout Job) -> Void) {
    guard var job = active[id] else { return }
    store(&job)
    job.asked.remove(piece)
    active[id] = job
    arm(id)
    finish(id)
  }

  private func ask(_ id: String) {
    guard var job = active[id] else { return }
    var missing: [Piece] = []
    if job.data == nil { missing.append(.clip) }
    if job.ahap == nil { missing.append(.ahap) }
    if job.plain == nil, !isOlder { missing.append(.plain) }
    if job.sound == nil { missing.append(.sound) }
    // A clip that is known to have no haptics needs nothing more.
    if let data = job.data, (data?.shape.lengthMs ?? 0) == 0 { missing = [] }
    let new = missing.filter { job.asked.insert($0).inserted }
    active[id] = job
    for piece in new {
      switch piece {
      case .clip: send("get_clip", ["clipId": id])
      case .ahap: send("get_ahap", ["clipId": id])
      case .plain: send("get_ahap", ["clipId": id, "emphasis": false])
      case .sound: send("get_audio", ["clipId": id, "binary": true])
      }
    }
    arm(id)
  }

  private func arm(_ id: String) {
    timers += 1
    let timer = timers
    active[id]?.timer = timer
    wait(Timing.replyMs) { [weak self] in self?.late(id, timer) }
  }

  private func late(_ id: String, _ timer: Int) {
    guard var job = active[id], job.timer == timer else { return }
    job.tries += 1
    job.asked = []
    active[id] = job
    if job.tries < Timing.tries {
      ask(id)
      return
    }
    active[id] = nil
    held[id] = job.lastUpdate
    // The older desktop never answers for a clip without haptics.
    if isOlder, job.data == nil, job.ahap == nil {
      deliver(id, job, data: nil)
    } else {
      failed.insert(id)
    }
    fill()
  }

  /// Delivers the clip once all of it is here.
  private func finish(_ id: String) {
    guard var job = active[id], let data = job.data else { return }
    if let data, data.shape.lengthMs > 0 {
      if isOlder { job.plain = job.ahap }
      // The player stops counting at the clip's length: a longer rendering could not be stopped.
      let limit = ((data.shape.amplitude.last?.ms ?? 0) + 0.5) / 1000
      if let ahap = job.ahap, ahap.end > limit { job.ahap = nil }
      if let plain = job.plain, plain.end > limit { job.plain = nil }
      active[id] = job
      guard job.ahap != nil, job.plain != nil, job.sound != nil else { return }
    }
    active[id] = nil
    held[id] = job.lastUpdate
    deliver(id, job, data: data)
    fill()
  }

  private func deliver(_ id: String, _ job: Job, data: Message.ClipData?) {
    let playable = (data?.shape.lengthMs ?? 0) > 0
    onFetched(
      Fetched(
        id: id, data: playable ? data : nil, ahap: playable ? job.ahap : nil,
        plain: playable ? job.plain : nil, sound: playable ? job.sound ?? nil : nil,
        lastUpdate: job.lastUpdate, isUpdate: job.isUpdate))
  }
}
