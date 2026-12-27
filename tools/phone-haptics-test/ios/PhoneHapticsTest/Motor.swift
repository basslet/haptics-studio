/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import CoreHaptics

/// The motor over Core Haptics: one engine for a run, with as many players of the same pattern as
/// the run takes in turn.
final class Motor {
  private var engine: CHHapticEngine?
  private var players: [any CHHapticAdvancedPatternPlayer] = []
  private var next = 0

  /// Makes a fresh engine for each run, so that a run does not inherit a reset or a stop of the
  /// engine before it.
  func prepare(_ clip: Clip, players count: Int) {
    stop()
    players = []
    next = 0
    do {
      let engine = try CHHapticEngine()
      engine.playsHapticsOnly = true
      // Core Haptics calls this off the main thread.
      engine.stoppedHandler = { @Sendable reason in log("haptic engine stopped: \(reason.rawValue)")
      }
      try engine.start()
      let pattern = try Self.pattern(clip)
      players = try (0..<count).map { _ in try engine.makeAdvancedPlayer(with: pattern) }
      self.engine = engine
    } catch {
      log("no haptics: \(error.localizedDescription)")
    }
  }

  /// Continuous events for the steps, and a tap at each onset for the attack of a click.
  private static func pattern(_ clip: Clip) throws -> CHHapticPattern {
    var events: [CHHapticEvent] = []
    var at = 0.0
    for step in clip.steps {
      let seconds = Double(step.ms) / 1000
      if step.strength > 0 {
        events.append(
          CHHapticEvent(
            eventType: .hapticContinuous, parameters: parameters(step.strength), relativeTime: at,
            duration: seconds))
      }
      at += seconds
    }
    events += clip.onsets.map {
      CHHapticEvent(
        eventType: .hapticTransient, parameters: parameters($0.strength), relativeTime: $0.seconds)
    }
    return try CHHapticPattern(events: events, parameters: [])
  }

  private static func parameters(_ strength: Float) -> [CHHapticEventParameter] {
    [
      CHHapticEventParameter(parameterID: .hapticIntensity, value: strength),
      CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.5),
    ]
  }

  /// Starts the next player; with `stopsBefore` the one that started last is stopped first.
  /// `false` if nothing plays; the log says why.
  func hit(stopsBefore: Bool) -> Bool {
    guard !players.isEmpty else { return false }
    do {
      if stopsBefore, next > 0 {
        try players[(next - 1) % players.count].stop(atTime: CHHapticTimeImmediate)
      }
      try players[next % players.count].start(atTime: CHHapticTimeImmediate)
    } catch {
      log("haptics failed: \(error.localizedDescription)")
      return false
    }
    next += 1
    return true
  }

  func stop() {
    for player in players { try? player.stop(atTime: CHHapticTimeImmediate) }
  }
}
