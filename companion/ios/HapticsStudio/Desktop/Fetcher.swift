/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// Gets the pieces of each clip: its haptics and both renderings, a few clips at a time, then
/// its sound, one sound at a time so that nothing waits long behind one. The open clip's sound
/// comes first, the others after the haptics of all. It asks for each once, and again when no
/// reply comes.
final class Fetcher {
  /// What became of a clip's sound.
  enum Audio {
    /// The clip has none.
    case silent
    /// The one the phone holds is still the one in the file.
    case held
    case new(Data)
    /// The clip has one, and it did not come.
    case missing
  }

  /// A clip with everything on the phone.
  struct Fetched {
    var id: String
    /// `nil` for a clip without haptics.
    var data: Message.ClipData?
    var ahap, plain: Message.Rendering?
    var audio: Audio
    var lastUpdate: Double
    /// Whether the desktop announced a change.
    var isUpdate: Bool
  }

  private enum Piece { case clip, ahap, plain }

  private struct Job {
    var lastUpdate: Double
    var isUpdate = false
    /// Outer `nil`: not here yet.
    var data: Message.ClipData??
    var ahap, plain: Message.Rendering?
    var audio: Audio?
    /// Asked for and not answered.
    var asked: Set<Piece> = []
    var tries = 0
    var timer = 0
  }

  /// A clip's sound, in the version the clip had when it was asked for.
  private struct Sound: Hashable {
    var id: String
    var version: String?
  }

  /// The older desktop knows no rendering without emphasis and leaves requests unanswered.
  var isOlder = false
  var send: (String, [String: Any]) -> Void = { _, _ in }
  /// The ids in the order of interest: the open clip first.
  var order: () -> [String] = { [] }
  /// Returns whether the clip could be kept as it is.
  var onFetched: (Fetched) -> Bool = { _ in true }
  var onFailed: (Set<String>) -> Void = { _ in }

  private let wait: Player.Wait
  /// Waiting for a place, for their small pieces, and for their sound.
  private var queued: [String: Job] = [:]
  private var active: [String: Job] = [:]
  private var waiting: [String: Job] = [:]
  private var sounding: Sound?
  private var soundTimer = 0
  /// How often the connection ended while a sound was on its way: it may be too long for it.
  private var dropped: [Sound: Int] = [:]
  /// `lastUpdate` of what is here, or was given up.
  private var held: [String: Double] = [:]
  /// The version of each sound on the phone.
  private var versions: [String: String] = [:]
  /// Clips of which something could not be loaded.
  private var failed: Set<String> = [] {
    didSet { if failed != oldValue { onFailed(failed) } }
  }
  private var timers = 0

  init(wait: @escaping Player.Wait) {
    self.wait = wait
  }

  /// Fetches the clip unless the phone holds it as of `lastUpdate`.
  func want(_ id: String, lastUpdate: Double) {
    if let job = active[id] ?? waiting[id] ?? queued[id] {
      if job.lastUpdate != lastUpdate { change(id) { $0.lastUpdate = lastUpdate } }
    } else if held[id] != lastUpdate {
      queued[id] = Job(lastUpdate: lastUpdate)
    }
  }

  /// The desktop announced a change: what is here of the clip is out of date.
  func updated(_ id: String, _ data: Message.ClipData?) {
    change(id) {
      $0.isUpdate = true
      $0.lastUpdate = data?.lastUpdate ?? $0.lastUpdate
      $0.data = .some(data)
    }
    fill()
  }

  func fill() {
    let ids = order()
    for (index, id) in ids.enumerated() where queued[id] != nil {
      // The open clip does not wait for a free place: there is one more for it.
      let places = Timing.clipsAtOnce + (index == 0 ? 1 : 0)
      guard active.count < places else { continue }
      active[id] = queued.removeValue(forKey: id)
      ask(id)
      // What came with an announcement may be all there is to get.
      finish(id)
    }
    askSound(ids)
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
    guard let asked = sounding, asked.id == id else { return }
    sounding = nil
    dropped[asked] = nil
    // What was behind it on the line is only now on its way.
    for id in active.keys { arm(id) }
    // A sound that changed while it was on its way is asked for again.
    // shortcut: an older desktop names no version, so there the old sound can be taken for the
    // new one, if it is read while the change is announced.
    if var job = waiting[id] ?? active[id], let data = job.data, data?.soundVersion == asked.version
    {
      job.audio = sound.map(Audio.new) ?? (asked.version == nil ? .silent : .missing)
      if waiting[id] != nil { waiting[id] = job } else { active[id] = job }
      finish(id)
    }
    fill()
  }

  /// Drops the clips the project no longer has.
  func keep(_ ids: Set<String>) {
    queued = queued.filter { ids.contains($0.key) }
    active = active.filter { ids.contains($0.key) }
    waiting = waiting.filter { ids.contains($0.key) }
    held = held.filter { ids.contains($0.key) }
    versions = versions.filter { ids.contains($0.key) }
    failed = failed.intersection(ids)
  }

  /// The connection is gone: nothing asked for will come. What failed is tried again.
  func reset() {
    queued = [:]
    active = [:]
    waiting = [:]
    if let sounding { dropped[sounding, default: 0] += 1 }
    sounding = nil
    for id in failed { held[id] = nil }
  }

  func forget() {
    reset()
    held = [:]
    versions = [:]
    dropped = [:]
    failed = []
  }

  /// Starts a clip over: what had come of it shows the state before.
  private func change(_ id: String, _ apply: (inout Job) -> Void) {
    var job = active[id] ?? waiting.removeValue(forKey: id) ?? queued[id] ?? Job(lastUpdate: 0)
    job.data = nil
    job.ahap = nil
    job.plain = nil
    job.audio = nil
    job.tries = 0
    apply(&job)
    guard active[id] != nil else {
      queued[id] = job
      return
    }
    active[id] = job
    // What is still asked for was not rendered yet, so it will show the change.
    ask(id)
    finish(id)
  }

  private func arrived(_ id: String, _ piece: Piece, _ store: (inout Job) -> Void) {
    // A reply nobody waits for must not postpone the others.
    guard var job = active[id], job.asked.remove(piece) != nil else { return }
    store(&job)
    active[id] = job
    arm(id)
    finish(id)
    fill()
  }

  private func ask(_ id: String) {
    guard var job = active[id] else { return }
    var missing: [Piece] = []
    if job.data == nil { missing.append(.clip) }
    if job.ahap == nil { missing.append(.ahap) }
    if job.plain == nil, !isOlder { missing.append(.plain) }
    // A clip that is known to have no haptics needs nothing more.
    if let data = job.data, (data?.shape.lengthMs ?? 0) == 0 { missing = [] }
    let new = missing.filter { job.asked.insert($0).inserted }
    active[id] = job
    for piece in new {
      switch piece {
      case .clip: send("get_clip", ["clipId": id])
      case .ahap: send("get_ahap", ["clipId": id])
      case .plain: send("get_ahap", ["clipId": id, "emphasis": false])
      }
    }
    arm(id)
  }

  private func sound(of id: String, _ job: Job) -> Sound {
    Sound(id: id, version: job.data??.soundVersion)
  }

  /// One at a time. A clip that had to be asked again is not waited for, and a sound that was on
  /// its way when the connection ended goes behind the others.
  private func askSound(_ ids: [String]) {
    guard sounding == nil, !waiting.isEmpty else { return }
    let isHapticsDone = queued.isEmpty && active.values.allSatisfy { $0.tries > 0 }
    let sounds = ids.compactMap { id in waiting[id].map { sound(of: id, $0) } }
    let drops = { [dropped] in dropped[$0, default: 0] }
    let next =
      isHapticsDone
      ? sounds.min { drops($0) < drops($1) }
      : sounds.first { $0.id == ids.first && drops($0) == 0 }
    guard let next else { return }
    timers += 1
    let timer = timers
    soundTimer = timer
    sounding = next
    send("get_audio", ["clipId": next.id, "binary": true])
    wait(isOlder ? Timing.replyMs : Timing.soundMs) { [weak self] in self?.lateSound(timer) }
  }

  private func lateSound(_ timer: Int) {
    guard let asked = sounding, soundTimer == timer else { return }
    sounding = nil
    if var job = waiting[asked.id] {
      job.tries += 1
      if job.tries >= Timing.tries { job.audio = .missing }
      waiting[asked.id] = job
      finish(asked.id)
    }
    fill()
  }

  private func arm(_ id: String) {
    timers += 1
    let timer = timers
    active[id]?.timer = timer
    wait(Timing.replyMs) { [weak self] in self?.late(id, timer) }
  }

  private func late(_ id: String, _ timer: Int) {
    guard var job = active[id], job.timer == timer else { return }
    // The desktop answers in order: behind a sound, nothing is late yet.
    if sounding != nil, !isOlder {
      arm(id)
      return
    }
    job.tries += 1
    job.asked = []
    active[id] = job
    if job.tries < Timing.tries {
      ask(id)
    } else {
      active[id] = nil
      // The older desktop never answers for a clip without haptics.
      if isOlder, job.data == nil, job.ahap == nil {
        deliver(id, job, data: nil, audio: .silent)
      } else {
        held[id] = job.lastUpdate
        failed.insert(id)
      }
    }
    fill()
  }

  /// Delivers the clip once all of it is here; with only the sound to come, it waits for that.
  private func finish(_ id: String) {
    guard var job = active[id] ?? waiting[id], let data = job.data else { return }
    var audio = Audio.silent
    if let data, data.shape.lengthMs > 0 {
      if isOlder { job.plain = job.ahap }
      // The player stops counting at the clip's length: a longer rendering could not be stopped.
      let limit = ((data.shape.amplitude.last?.ms ?? 0) + 0.5) / 1000
      if let ahap = job.ahap, ahap.end > limit { job.ahap = nil }
      if let plain = job.plain, plain.end > limit { job.plain = nil }
      if active[id] != nil { active[id] = job }
      guard job.ahap != nil, job.plain != nil else { return }
      let isHeld = data.soundVersion != nil && data.soundVersion == versions[id]
      if dropped[sound(of: id, job), default: 0] >= Timing.tries { job.audio = .missing }
      guard let known = !data.hasSound ? .silent : isHeld ? .held : job.audio else {
        if active.removeValue(forKey: id) != nil {
          job.tries = 0
          waiting[id] = job
        }
        return
      }
      audio = known
    }
    active[id] = nil
    waiting[id] = nil
    deliver(id, job, data: data, audio: audio)
  }

  private func deliver(_ id: String, _ job: Job, data: Message.ClipData?, audio: Audio) {
    held[id] = job.lastUpdate
    let playable = (data?.shape.lengthMs ?? 0) > 0
    let kept = onFetched(
      Fetched(
        id: id, data: playable ? data : nil, ahap: playable ? job.ahap : nil,
        plain: playable ? job.plain : nil, audio: audio, lastUpdate: job.lastUpdate,
        isUpdate: job.isUpdate))
    if kept {
      versions[id] = playable ? data?.soundVersion : nil
      failed.remove(id)
    } else {
      failed.insert(id)
    }
  }
}
