/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import AVFoundation
import Observation
import UIKit
import os

private nonisolated let logger = Logger(
  subsystem: "io.github.basslet.phonehapticstest", category: "HapticTest")

/// Everything the app reports. `devicectl ... --console` shows it on the Mac.
nonisolated func log(_ line: String) { logger.notice("\(line, privacy: .public)") }

/// When the motor starts, seen from the sound's start.
enum MotorStart: String, CaseIterable {
  case atOnce = "at once"
  case withSound = "with the sound's start"
  case withEar = "after the output's delay too"
}

/// Fires hits by a timer and writes every start to the log.
@Observable
final class Bench {
  static let periodsMs = [200, 150, 100, 80, 64, 50]
  private static let count = 20

  private let motor = Motor()
  private let speaker = Speaker()
  private var run: Task<Void, Never>?
  private(set) var status = "Ready"

  /// Ends the run that goes on, if any, and waits for it to clean up before `work` begins.
  private func start(_ work: @escaping () async -> Void) {
    let before = run
    before?.cancel()
    run = Task {
      await before?.value
      // A screen that locks would end the run.
      UIApplication.shared.isIdleTimerDisabled = true
      await work()
      if Task.isCancelled { return }
      UIApplication.shared.isIdleTimerDisabled = false
      status = "Done"
      log("all runs done")
    }
  }

  func stop() {
    run?.cancel()
    motor.stop()
    speaker.stop()
    UIApplication.shared.isIdleTimerDisabled = false
    status = "Stopped"
  }

  /// Ends the run: a screen that says "Done" would pass for a run that played. The run that was
  /// cancelled must not end the one after it.
  private func failed() {
    if Task.isCancelled { return }
    stop()
    status = "Failed, see the log"
  }

  /// The motor alone: 20 hits, `periodMs` apart.
  func motorAlone(_ clip: Clip, every periodMs: Int, stopsBefore: Bool, players: Int) {
    start { [self] in
      motor.prepare(clip, players: players)
      status = "Motor alone, \(periodMs) ms"
      log(
        "\(clip.name), \(Self.count) hits every \(periodMs) ms, motor alone, "
          + "\(stopsBefore ? "with" : "no") stop before, \(players) players, \(Speaker.values())")
      await each(clip, periodMs) { motor.hit(stopsBefore: stopsBefore) }
      motor.stop()
    }
  }

  /// Motor and sound: one run for each block, way and period, one after the other.
  func withSound(
    _ clip: Clip, ways: [Way], blocks: [Block], periods: [Int], stopsBefore: Bool, players: Int
  ) {
    start { [self] in
      for block in blocks {
        for way in ways {
          for periodMs in periods {
            if Task.isCancelled { return }
            await hits(clip, way, block, periodMs, stopsBefore: stopsBefore, players: players)
          }
        }
      }
    }
  }

  private func hits(
    _ clip: Clip, _ way: Way, _ block: Block, _ periodMs: Int, stopsBefore: Bool, players: Int
  ) async {
    guard await speaker.prepare(clip, block: block), !Task.isCancelled else { return failed() }
    motor.prepare(clip, players: players)
    status = "\(way.rawValue), \(block.rawValue) block, \(periodMs) ms"
    log(
      "\(clip.name), \(Self.count) hits every \(periodMs) ms, \(way.rawValue), "
        + "\(block.rawValue) block, \(stopsBefore ? "with" : "no") stop before, "
        + "\(players) players, \(Speaker.values())")
    // The time of day keeps one run's recording from overwriting the one before.
    speaker.record("hits-\(Int(Date.now.timeIntervalSince1970))-\(way)-\(block)-\(periodMs)")
    let lead = speaker.lead(blocks: 1)
    if way != .restarted { speaker.startPlayer() }
    await each(clip, periodMs) {
      motor.hit(stopsBefore: stopsBefore) && speaker.hit(way, lead: lead)
    }
    speaker.stop()
    motor.stop()
  }

  /// One hit a second with its sound at an exact time; the motor starts as `start` says.
  func inStep(_ clip: Clip, _ motorStart: MotorStart, block: Block) {
    start { [self] in
      guard await speaker.prepare(clip, block: block), !Task.isCancelled else { return failed() }
      motor.prepare(clip, players: 1)
      // A sound that comes late or cut would spoil the judgement of what is in step.
      let lead = speaker.lead(blocks: 2)
      let wait =
        switch motorStart {
        case .atOnce: 0.0
        case .withSound: lead
        case .withEar: lead + AVAudioSession.sharedInstance().outputLatency
        }
      status = "In step: motor \(motorStart.rawValue)"
      log(
        "\(clip.name), \(Self.count) hits every 1000 ms, in step, motor \(motorStart.rawValue): "
          + String(format: "%.1f ms after the timer, sound %.1f ms, ", wait * 1000, lead * 1000)
          + "\(block.rawValue) block, \(Speaker.values())")
      speaker.startPlayer()
      let mine = run
      await each(clip, 1000) {
        let due = ContinuousClock.now + .seconds(wait)
        guard speaker.hit(.exact, lead: lead) else { return false }
        if wait == 0 { return motor.hit(stopsBefore: false) }
        Task {
          try? await ContinuousClock().sleep(until: due, tolerance: .zero)
          // A cancel does not reach this task, and `run` may be the next one by now.
          if mine?.isCancelled == false, !motor.hit(stopsBefore: false) { failed() }
        }
        return true
      }
      speaker.stop()
    }
  }

  /// Calls `play` 20 times by a timer and logs how late each call came and how long it took. Returns
  /// when the last hit has played out.
  private func each(_ clip: Clip, _ periodMs: Int, _ play: () -> Bool) async {
    let clock = ContinuousClock()
    let first = clock.now
    for hit in 0..<Self.count {
      let due = first + .milliseconds(periodMs * (hit + 1))
      try? await clock.sleep(until: due, tolerance: .zero)
      if Task.isCancelled { return }
      let at = clock.now
      guard play() else { return failed() }
      let late = (at - due) / .milliseconds(1)
      let took = (clock.now - at) / .milliseconds(1)
      log(String(format: "hit %d %.1f ms late, called for %.1f ms", hit + 1, late, took))
    }
    try? await Task.sleep(for: .seconds(clip.seconds + 0.5))
  }
}
