/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// What was touched, and what the player is told to do about it.
extension PlayModel {
  /// The finger of a screen reader's turns, which no touch uses.
  private static let readerFinger = -1

  func send(_ event: PlayLogic.Event, to voice: Voice = .play) {
    let presses: Bool
    switch event {
    case .press(let finger):
      if finger != Self.readerFinger {
        dropReader()
        if logics[voice]?.finger == nil { lastHitAt = nil }
      }
      presses = true
    case .activate:
      presses = true
    default:
      presses = false
    }
    if presses {
      // One button plays at a time.
      for other in Voice.allCases where other != voice && logics[other] != nil {
        send(.leave, to: other)
      }
    }
    // Play is used again, so the player has to hold its clip.
    if presses, voice != .lesson { clearStage() }
    guard let clip = clip(of: voice) else { return }
    let mode = mode(of: voice)
    let lengthMs = clip.shape.lengthMs
    var logic = logics[voice] ?? PlayLogic(mode: mode, lengthMs: lengthMs, gripDeg: gripDeg)
    // An edit or another mode counts from the first press that finds the button at rest.
    if presses, logic.isIdle, logic.mode != mode || logic.lengthMs != lengthMs {
      logic = PlayLogic(mode: mode, lengthMs: lengthMs, gripDeg: gripDeg)
    }
    let command = logic.on(event, atMs: now())
    logics[voice] = logic
    if let command { perform(command, voice, clip) }
    switch event {
    case .press where command == .stop: halted = voice
    // A second finger's release is not the one that holds the clip stopped.
    case .release, .cancel, .leave: if logic.finger == nil, halted == voice { halted = nil }
    default: break
    }
  }

  private func perform(_ command: PlayLogic.Command, _ voice: Voice, _ clip: RenderedClip) {
    player.perform(
      command, repeats: mode(of: voice) == .loop,
      asDesigned: voice == .designed || voice == .lesson)
    switch command {
    // An edit took the haptics away while the logic still played: nothing started.
    case .start where clip.shape.lengthMs == 0:
      _ = logics[voice]?.on(.ended, atMs: now())
      playing = nil
      lit = nil
    case .start:
      starts += 1
      playing = voice
      lit = Lit(voice: voice, clip: clip, startedAt: now())
    case .stop:
      playing = nil
      lit = nil
    }
  }

  /// Haptics and sound are over; the last bars stay lit for their time.
  func ended() {
    guard let voice = playing else { return }
    playing = nil
    send(.ended, to: voice)
    dropReader()
    let number = starts
    guard let lit else { return }
    let left = lit.startedAt + Double(lit.clip.shape.lengthMs) + Constants.minLitMs - now()
    guard left > 0 else {
      self.lit = nil
      return
    }
    wait(Int(left.rounded(.up))) { [weak self] in
      if let self, number == starts { self.lit = nil }
    }
  }

  /// Every way of leaving what plays: another clip, mode, tab or step, a panel, the background.
  /// A clip picked on the computer changes Play and leaves a lesson alone.
  func leave(keepingStage: Bool = false) {
    for voice in Voice.allCases where logics[voice] != nil {
      if !(keepingStage && voice == .lesson) { send(.leave, to: voice) }
    }
    if keepingStage, halted == .lesson || lit?.voice == .lesson { return }
    halted = nil
    lit = nil
  }

  /// How long ago the ring of this button started, or `nil` while it is dark.
  func elapsed(_ voice: Voice) -> Double? {
    guard let lit, lit.voice == voice else { return nil }
    return frozenMs ?? (now() - lit.startedAt)
  }

  /// The grip in Scroll moved by `degrees`.
  func turn(_ degrees: Double, finger: Int) {
    guard mode == .scroll, logics[.play]?.finger == finger else { return }
    gripDeg += degrees
    turned = true
    let before = starts
    send(.turn(degrees: degrees, finger: finger))
    guard starts != before else { return }
    if let lastHitAt { gapMs = Int((now() - lastHitAt).rounded()) }
    lastHitAt = now()
  }

  /// A screen reader turns the ring `steps` steps. Its finger stays down, so that the hit
  /// is heard to its end.
  func adjust(_ steps: Int) {
    guard mode == .scroll else { return }
    if logics[.play]?.finger != Self.readerFinger { send(.press(finger: Self.readerFinger)) }
    turn(Double(steps) * 360 / Double(Constants.scrollStepsPerTurn), finger: Self.readerFinger)
  }

  private func dropReader() {
    if logics[.play]?.finger == Self.readerFinger { send(.release(finger: Self.readerFinger)) }
  }
}

#if DEBUG
  /// States for a picture: nothing runs, and the clock of the ring stands still.
  extension PlayModel {
    func stop(at elapsedMs: Double, halted: Bool) {
      frozenMs = elapsedMs
      lit =
        halted ? nil : clip.map { Lit(voice: .play, clip: $0, startedAt: now() - elapsedMs) }
      playing = halted ? nil : .play
      self.halted = halted ? .play : nil
    }

    func turned(to degrees: Double, gapMs: Int) {
      gripDeg = degrees
      turned = true
      self.gapMs = gapMs > 0 ? gapMs : nil
    }
  }
#endif
