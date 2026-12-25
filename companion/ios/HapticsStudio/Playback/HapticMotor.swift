/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import CoreHaptics
import UIKit
import os

private let logger = Logger(
  subsystem: "io.github.basslet.hapticsstudio.companion", category: "HapticMotor")

/// The vibration motor, over Core Haptics. The two patterns of a clip have an engine each, so
/// that the curves of the continuous one do not reach the taps.
final class HapticMotor: Motor {
  let isAvailable = CHHapticEngine.capabilitiesForHardware().supportsHaptics
  var onStopped: (() -> Void)?
  var onRenewed: (() -> Void)?
  private var engines: [CHHapticEngine] = []
  /// Counts the sets of engines, so that players know whether theirs are still there.
  private var generation = 0
  private var activation: (any NSObjectProtocol)?

  init() {
    guard isAvailable else { return }
    activation = NotificationCenter.default.addObserver(
      forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main
    ) { @Sendable [weak self] _ in
      MainActor.assumeIsolated { self?.renew() }
    }
    warmUp()
  }

  func prepare(_ ahap: Ahap, lengthMs: Int) -> (any MotorVoice)? {
    guard isAvailable else { return nil }
    let voice: Voice
    do {
      let patterns = try [ahap.continuous, ahap.transients].compactMap { try $0.map(Self.pattern) }
      voice = Voice(motor: self, patterns: patterns, seconds: Double(lengthMs) / 1000)
    } catch {
      logger.error("A clip cannot be played: \(error.localizedDescription)")
      return nil
    }
    // Players made now spare the press the wait. Where the system refuses, as during a call, the
    // press makes them.
    voice.warmUp()
    return voice
  }

  static func pattern(_ pattern: Ahap.Pattern) throws -> CHHapticPattern {
    let data = try JSONEncoder().encode(pattern)
    let object = try JSONSerialization.jsonObject(with: data) as? [String: Any] ?? [:]
    return try CHHapticPattern(
      dictionary: Dictionary(
        uniqueKeysWithValues: object.map { (CHHapticPattern.Key(rawValue: $0.key), $0.value) }))
  }

  /// Back in the app: fresh engines, so that a late report about the old ones drops nothing.
  private func renew() {
    lost(generation)
    warmUp()
    onRenewed?()
  }

  /// Starts the engines ahead of a press. A failure is tried again at the press.
  private func warmUp() {
    do { _ = try started() } catch {
      logger.error("No haptic engine: \(error.localizedDescription)")
      lost(generation)
    }
  }

  private func started() throws -> [CHHapticEngine] {
    if engines.isEmpty {
      generation += 1
      let number = generation
      engines = try (0..<2).map { _ in try engine(number) }
    }
    for engine in engines { try engine.start() }
    return engines
  }

  private func engine(_ number: Int) throws -> CHHapticEngine {
    let engine = try CHHapticEngine()
    engine.playsHapticsOnly = true
    // Core Haptics calls both off the main thread.
    engine.stoppedHandler = { @Sendable [weak self] _ in
      Task { @MainActor in self?.lost(number) }
    }
    engine.resetHandler = { @Sendable [weak self] in
      Task { @MainActor in self?.lost(number) }
    }
    return engine
  }

  /// The system took the engines away; the next start makes fresh ones.
  private func lost(_ number: Int) {
    guard number == generation, !engines.isEmpty else { return }
    discard()
    onStopped?()
  }

  private func discard() {
    engines = []
  }

  private final class Voice: MotorVoice {
    private let motor: HapticMotor
    private let patterns: [CHHapticPattern]
    private let seconds: Double
    private var made: [any CHHapticAdvancedPatternPlayer] = []
    private var generation = 0

    init(motor: HapticMotor, patterns: [CHHapticPattern], seconds: Double) {
      self.motor = motor
      self.patterns = patterns
      self.seconds = seconds
    }

    /// The players, made anew when their engines are gone.
    func players() throws -> [any CHHapticAdvancedPatternPlayer] {
      let engines = try motor.started()
      if made.isEmpty || generation != motor.generation {
        made = try zip(engines, patterns).map { try $0.makeAdvancedPlayer(with: $1) }
        generation = motor.generation
      }
      return made
    }

    func warmUp() {
      do { _ = try players() } catch {
        logger.error("No haptic player yet: \(error.localizedDescription)")
      }
    }

    func play(repeats: Bool) {
      // The second try has fresh engines.
      for _ in 0..<2 {
        do {
          for player in try players() {
            player.loopEnabled = repeats
            player.loopEnd = seconds
            try player.start(atTime: CHHapticTimeImmediate)
          }
          return
        } catch {
          logger.error("Haptics did not start: \(error.localizedDescription)")
          motor.discard()
        }
      }
    }

    func stop() {
      for player in made {
        do { try player.stop(atTime: CHHapticTimeImmediate) } catch {
          logger.error("Haptics did not stop: \(error.localizedDescription)")
        }
      }
    }
  }
}
