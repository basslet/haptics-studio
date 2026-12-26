/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Observation

/// Plays what `PlayLogic` commands. It holds no rule about modes.
@Observable final class Player {
  /// Calls `then` after `ms`.
  typealias Wait = @MainActor (_ ms: Int, _ then: @escaping @MainActor () -> Void) -> Void

  /// A clip with its motor and sound made ready.
  private struct Ready {
    var clip: RenderedClip
    var motor: (any MotorVoice)?
    /// The clip as designed, held beside `motor` while a simpler phone is played.
    var designed: (any MotorVoice)?
    var sound: (any SoundVoice)?
  }

  private enum Half { case haptics, sound }

  /// The simpler phone to play like, or `nil`. A running play keeps what it began with.
  var simpler: Settings? {
    didSet {
      ready = ready.mapValues {
        let designed = oldValue == nil ? $0.motor : $0.designed
        return Ready(
          clip: $0.clip, motor: motorVoice($0.clip, simpler),
          designed: simpler == nil ? nil : designed, sound: $0.sound)
      }
    }
  }
  /// Haptics and sound of the last `start` are both over: send `ended` to `PlayLogic`.
  @ObservationIgnored var onEnded: (() -> Void)?
  /// The system cut the running play off: send `leave` to `PlayLogic`.
  @ObservationIgnored var onCut: (() -> Void)?
  /// Whether the open clip has a sound that can be read.
  private(set) var hasSound = false
  private(set) var isVolumeZero: Bool
  var hasHaptics: Bool { motor.isAvailable }

  @ObservationIgnored private let motor: any Motor
  @ObservationIgnored private let sound: any Sound
  @ObservationIgnored private let wait: Wait
  /// The open clip and its neighbours, by id.
  @ObservationIgnored private var ready: [String: Ready] = [:]
  @ObservationIgnored private var openID: String?
  @ObservationIgnored private var running: Ready?
  /// Counts the plays, so that what an earlier one still reports is not taken for this one.
  @ObservationIgnored private var playNumber = 0
  /// What the running play still waits for before it has ended.
  @ObservationIgnored private var waiting: Set<Half> = []

  init(motor: any Motor, sound: any Sound, wait: @escaping Wait = Player.sleep) {
    self.motor = motor
    self.sound = sound
    self.wait = wait
    isVolumeZero = sound.isVolumeZero
    motor.onStopped = { [weak self] in self?.cut() }
    motor.onRenewed = { [weak self] in
      for clip in (self?.ready ?? [:]).values {
        clip.motor?.warmUp()
        clip.designed?.warmUp()
      }
    }
    sound.onInterrupted = { [weak self] in self?.cut() }
    sound.onVolumeChange = { [weak self] in
      guard let self else { return }
      isVolumeZero = self.sound.isVolumeZero
    }
  }

  static func sleep(ms: Int, then: @escaping @MainActor () -> Void) {
    Task {
      // Nothing cancels this task; a play that is over is told apart by its number.
      try? await Task.sleep(for: .milliseconds(ms))
      then()
    }
  }

  /// Makes a clip and its neighbours ready to be pressed. Opening another clip stops the one
  /// that plays.
  func open(_ clip: RenderedClip, neighbours: [RenderedClip] = []) {
    if clip.id != openID { stop() }
    openID = clip.id
    var next: [String: Ready] = [:]
    for clip in [clip] + neighbours where next[clip.id] == nil {
      next[clip.id] = ready[clip.id].flatMap { $0.clip == clip ? $0 : nil } ?? load(clip)
    }
    ready = next
    hasSound = ready[clip.id]?.sound != nil
  }

  /// The clip was edited: haptics and sound are read again, also when only a file changed.
  /// A running play ends as it began.
  func update(_ clip: RenderedClip) {
    guard ready[clip.id] != nil else { return }
    ready[clip.id] = load(clip)
    if clip.id == openID { hasSound = ready[clip.id]?.sound != nil }
  }

  /// Every `start` cuts off the play that runs. `asDesigned` leaves the simpler phone out.
  func perform(_ command: PlayLogic.Command, repeats: Bool, asDesigned: Bool = false) {
    stop()
    guard command == .start, let openID, var next = ready[openID] else { return }
    if asDesigned, simpler != nil { next.motor = next.designed }
    let lengthMs = next.clip.shape.lengthMs
    guard lengthMs > 0 else { return }
    playNumber += 1
    let number = playNumber
    running = next
    waiting = [.haptics, .sound]
    next.motor?.play(repeats: repeats)
    let heard = next.sound?.play(everyMs: repeats ? lengthMs : nil) { [weak self] in
      self?.over(.sound, of: number)
    }
    guard !repeats else { return }
    // A clip is as long as its haptics, also where there is no motor to report it.
    wait(lengthMs) { [weak self] in self?.over(.haptics, of: number) }
    if heard != true { over(.sound, of: number) }
  }

  private func over(_ half: Half, of number: Int) {
    guard number == playNumber, running != nil else { return }
    waiting.remove(half)
    guard waiting.isEmpty else { return }
    running = nil
    onEnded?()
  }

  private func stop() {
    guard let stopped = running else { return }
    running = nil
    playNumber += 1
    stopped.motor?.stop()
    stopped.sound?.stop()
  }

  private func cut() {
    guard running != nil else { return }
    stop()
    onCut?()
  }

  // shortcut: decodes on the main thread; move off it if opening a clip is felt to stall.
  private func load(_ clip: RenderedClip) -> Ready {
    Ready(
      clip: clip, motor: motorVoice(clip, simpler),
      designed: simpler == nil ? nil : motorVoice(clip, nil),
      sound: clip.sound.flatMap { sound.prepare($0, trimAt: clip.trimAt) })
  }

  private func motorVoice(_ clip: RenderedClip, _ simpler: Settings?) -> (any MotorVoice)? {
    guard clip.shape.lengthMs > 0, let ahap = rendering(clip, simpler) else { return nil }
    return motor.prepare(ahap, lengthMs: clip.shape.lengthMs)
  }

  /// A phone without emphasis starts from the rendering without it.
  private func rendering(_ clip: RenderedClip, _ simpler: Settings?) -> Ahap? {
    guard let simpler else { return clip.ahap }
    let source = Simpler.Rules(simpler).emphasis ? clip.ahap : clip.withoutEmphasis
    return source.map { Simpler.apply(simpler, to: $0) }
  }
}
