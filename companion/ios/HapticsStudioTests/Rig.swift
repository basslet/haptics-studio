/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

/// A recorded motor and sound, and a clock the test moves.
final class Rig: Motor, Sound {
  private(set) var calls: [String] = []
  /// What was made ready, as "motor kick" and "sound kick".
  private(set) var prepared: [String] = []
  private(set) var shapes: [Shape] = []
  private(set) var trims: [Double?] = []
  /// The system's callback of every play of a sound, in order.
  private(set) var soundDone: [@MainActor () -> Void] = []
  private(set) var now = 0.0
  private var timers: [(at: Double, run: @MainActor () -> Void)] = []

  var isAvailable = true
  var isVolumeZero = false
  var onVolumeChange: (() -> Void)?
  var onStopped: (() -> Void)?
  var onRenewed: (() -> Void)?
  var onInterrupted: (() -> Void)?
  /// Milliseconds a sound lasts, by its file name; 100 when not named.
  var soundMs: [String: Int] = [:]
  var unreadable: Set<String> = []
  var soundStarts = true

  lazy var player = Player(motor: self, sound: self) { [unowned self] ms, then in after(ms, then) }

  func after(_ ms: Int, _ then: @escaping @MainActor () -> Void) {
    timers.append((now + Double(ms), then))
  }

  func prepare(_ shape: Shape) -> (any MotorVoice)? {
    guard isAvailable else { return nil }
    let scalars = shape.amplitude.compactMap { Unicode.Scalar(UInt32($0.ms) & 0x1FFFFF) }
    let name =
      String(String.UnicodeScalarView(scalars))
      // `clip` gives none, but every simpler phone changes it.
      + (shape.frequency.isEmpty ? "" : " simpler")
    prepared.append("motor \(name)")
    shapes.append(shape)
    return Voice(rig: self, name: name)
  }

  func prepare(_ url: URL, trimAt: Double?) -> (any SoundVoice)? {
    let name = url.lastPathComponent
    guard !unreadable.contains(name) else { return nil }
    prepared.append("sound \(name)")
    trims.append(trimAt)
    return Voice(rig: self, name: name)
  }

  /// Moves the clock and fires what falls due, in order.
  func advance(_ ms: Double) {
    let end = now + ms
    while let next = timers.filter({ $0.at <= end }).min(by: { $0.at < $1.at }) {
      timers.remove(at: timers.firstIndex { $0.at == next.at }!)
      now = next.at
      next.run()
    }
    now = end
  }

  /// The calls since the last time this was asked.
  func take() -> [String] {
    defer { calls = [] }
    return calls
  }

  private final class Voice: MotorVoice, SoundVoice {
    unowned let rig: Rig
    let name: String

    init(rig: Rig, name: String) {
      self.rig = rig
      self.name = name
    }

    func warmUp() { rig.calls.append("motor warm \(name)") }

    func play(repeats: Bool) {
      rig.calls.append("motor play \(name)\(repeats ? " repeating" : "")")
    }

    func play(everyMs: Int?, done: @escaping @MainActor () -> Void) -> Bool {
      guard rig.soundStarts else { return false }
      rig.calls.append("sound play \(name)\(everyMs.map { " every \($0)" } ?? "")")
      rig.soundDone.append(done)
      if everyMs == nil {
        rig.timers.append((rig.now + Double(rig.soundMs[name] ?? 100), done))
      }
      return true
    }

    func stop() {
      rig.calls.append("\(name.hasSuffix(".wav") ? "sound" : "motor") stop \(name)")
    }
  }
}

/// A clip whose recorded motor calls carry `name`: its points spell it, one letter each.
func clip(
  _ name: String, ms: Int, sound: String? = "", trimAt: Double? = nil
) -> Clip {
  let letters = name.unicodeScalars.enumerated().map {
    Shape.Point(ms: Double($0 << 21 | Int($1.value)), value: 0)
  }
  return Clip(
    id: name, name: name,
    shape: Shape(lengthMs: ms, amplitude: letters, frequency: [], emphasis: []),
    sound: sound.map { URL(filePath: "/clips/\($0.isEmpty ? "\(name).wav" : $0)") },
    trimAt: trimAt)
}

/// The Play screen as far as playing goes: `PlayLogic` in front of the `Player`.
final class Screen {
  let rig = Rig()
  private(set) var logic: PlayLogic
  private var mode: PlayMode
  private let lengthMs: Int
  private(set) var ended = 0

  init(_ mode: PlayMode, _ clip: Clip, soundMs: Int? = nil) {
    self.mode = mode
    lengthMs = clip.shape.lengthMs
    logic = PlayLogic(mode: mode, lengthMs: clip.shape.lengthMs)
    if let soundMs { rig.soundMs["\(clip.id).wav"] = soundMs }
    rig.player.onEnded = { [unowned self] in
      ended += 1
      send(.ended)
    }
    rig.player.onCut = { [unowned self] in send(.leave) }
    rig.player.open(clip)
  }

  func send(_ event: PlayLogic.Event) {
    if let command = logic.on(event, atMs: rig.now) {
      rig.player.perform(command, repeats: mode == .loop)
    }
  }

  /// As the screen does it: leave, then a `PlayLogic` of the other mode.
  func change(to mode: PlayMode) {
    send(.leave)
    self.mode = mode
    logic = PlayLogic(mode: mode, lengthMs: lengthMs)
  }

  func press() { send(.press(finger: 1)) }
  func release() { send(.release(finger: 1)) }
}
