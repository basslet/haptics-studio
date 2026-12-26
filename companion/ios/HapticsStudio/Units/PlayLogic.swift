/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

nonisolated enum PlayMode: String, Sendable {
  case oneshot, hold, loop, scroll
}

/// When a clip starts and stops. The caller gives the time of each event.
nonisolated struct PlayLogic: Sendable {
  enum Event: Sendable {
    case press(finger: Int)
    case release(finger: Int)
    case cancel(finger: Int)
    /// How far the grip moved since the last event, clockwise positive.
    case turn(degrees: Double, finger: Int)
    /// A screen reader's press.
    case activate
    case leave
    /// Haptics and sound of the last `start` are both over.
    case ended
  }
  enum Command: String, Sendable { case start, stop }

  let mode: PlayMode
  let lengthMs: Int
  private var playing = false
  /// The finger that is down.
  private(set) var finger: Int?
  private var stoppingPressAt: Double?
  /// The grip's position, added up over every turn; 0 is on a step. It stays across presses.
  private var turnedDeg: Double
  private var lastHitAt: Double?
  private var hitIsDue = false

  init(mode: PlayMode, lengthMs: Int, gripDeg: Double = 0) {
    self.mode = mode
    self.lengthMs = lengthMs
    turnedDeg = gripDeg
  }

  /// Nothing plays and no finger is down: nothing is lost by starting over.
  var isIdle: Bool { !playing && finger == nil }

  mutating func on(_ event: Event, atMs: Double) -> Command? {
    guard lengthMs > 0 else { return nil }
    switch event {
    case .press(let pressing): return press(pressing, atMs: atMs)
    case .release(let lifted), .cancel(let lifted): return release(lifted, atMs: atMs)
    case .turn(let degrees, let turning):
      return turning == finger && mode == .scroll ? turn(degrees, atMs: atMs) : nil
    case .activate:
      guard mode != .scroll, finger == nil else { return nil }
      return playing ? stop() : start()
    case .leave:
      lift()
      return playing ? stop() : nil
    case .ended:
      playing = false
      return nil
    }
  }

  private mutating func press(_ pressing: Int, atMs: Double) -> Command? {
    guard finger == nil else { return nil }
    finger = pressing
    switch mode {
    case .scroll:
      return nil
    case .oneshot where playing && lengthMs >= Constants.stoppableLengthMs:
      stoppingPressAt = atMs
      return stop()
    case .oneshot, .hold, .loop:
      return start()
    }
  }

  private mutating func release(_ lifted: Int, atMs: Double) -> Command? {
    guard lifted == finger else { return nil }
    let stoppedAt = stoppingPressAt
    lift()
    if mode == .oneshot {
      guard let stoppedAt, atMs - stoppedAt < Constants.holdToStopMs else { return nil }
      return start()
    }
    return playing ? stop() : nil
  }

  private mutating func turn(_ degrees: Double, atMs: Double) -> Command? {
    let step = 360 / Double(Constants.scrollStepsPerTurn)
    let before = turnedDeg / step
    turnedDeg += degrees
    let after = turnedDeg / step
    let reached =
      degrees > 0
      ? after.rounded(.down) > before.rounded(.down)
      : after.rounded(.up) < before.rounded(.up)
    guard reached || hitIsDue else { return nil }
    if let lastHitAt, atMs - lastHitAt < Constants.minHitGapMs {
      hitIsDue = true
      return nil
    }
    hitIsDue = false
    lastHitAt = atMs
    return start()
  }

  private mutating func lift() {
    finger = nil
    stoppingPressAt = nil
    hitIsDue = false
  }

  private mutating func start() -> Command {
    playing = true
    return .start
  }

  private mutating func stop() -> Command {
    playing = false
    return .stop
  }
}
