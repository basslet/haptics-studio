/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

/// One test per row of the design's "Play modes", and the ways of leaving Play.
struct PlayModeTests {
  private let start = ["motor play kick", "sound play kick.wav"]
  private let stop = ["motor stop kick", "sound stop kick.wav"]

  @Test func oneShotPlaysTheWholeClip() {
    let screen = Screen(.oneshot, clip("kick", ms: 2000), soundMs: 1500)
    screen.press()
    screen.release()
    #expect(screen.rig.take() == start)
    screen.rig.advance(1999)
    #expect(screen.ended == 0)
    screen.rig.advance(1)
    #expect(screen.ended == 1)
    #expect(screen.rig.take() == [])
  }

  @Test func oneShotStopsOnPressAndHoldAndATapRestarts() {
    let screen = Screen(.oneshot, clip("kick", ms: 2000))
    screen.press()
    screen.release()
    screen.rig.advance(500)
    _ = screen.rig.take()
    screen.press()
    #expect(screen.rig.take() == stop)
    screen.rig.advance(500)
    screen.release()
    #expect(screen.rig.take() == [])
    screen.press()
    screen.release()
    screen.rig.advance(100)
    _ = screen.rig.take()
    screen.press()
    screen.rig.advance(100)
    screen.release()
    #expect(screen.rig.take() == stop + start)
  }

  @Test func aShortOneShotStartsAgainOnEveryPress() {
    let screen = Screen(.oneshot, clip("kick", ms: 500))
    screen.press()
    screen.release()
    screen.rig.advance(100)
    screen.press()
    #expect(screen.rig.take() == start + stop + start)
  }

  @Test func holdPlaysOnceWhilePressed() {
    let screen = Screen(.hold, clip("kick", ms: 2000))
    screen.press()
    screen.rig.advance(300)
    screen.release()
    #expect(screen.rig.take() == start + stop)
    screen.rig.advance(5000)
    #expect(screen.ended == 0)
    screen.press()
    screen.rig.advance(2000)
    #expect(screen.ended == 1)
    screen.release()
    #expect(screen.rig.take() == start)
  }

  @Test func loopRepeatsInTheSystemUntilRelease() {
    let screen = Screen(.loop, clip("kick", ms: 785), soundMs: 2000)
    screen.press()
    #expect(screen.rig.take() == ["motor play kick repeating", "sound play kick.wav every 785"])
    screen.rig.advance(60_000)
    #expect(screen.ended == 0)
    #expect(screen.rig.take() == [])
    screen.release()
    #expect(screen.rig.take() == stop)
  }

  @Test func inScrollEachHitCutsTheOneBefore() {
    let screen = Screen(.scroll, clip("kick", ms: 2000))
    screen.press()
    screen.send(.turn(degrees: 30, finger: 1))
    screen.rig.advance(100)
    screen.send(.turn(degrees: 30, finger: 1))
    screen.release()
    #expect(screen.rig.take() == start + stop + start + stop)
  }

  /// Leaving for a tab, a panel or the background is this one event; the screens send it.
  /// Another clip is not here: `PlayerTests` shows that opening one stops by itself.
  @Test(arguments: [PlayMode.oneshot, .hold, .loop, .scroll])
  func leavingPlayStopsAndComingBackDoesNotResume(mode: PlayMode) {
    let screen = Screen(mode, clip("kick", ms: 2000))
    screen.press()
    if mode == .scroll { screen.send(.turn(degrees: 30, finger: 1)) }
    _ = screen.rig.take()
    screen.send(.leave)
    #expect(screen.rig.take() == stop)
    // Coming back: the same clip is opened again, and the finger lifts.
    screen.rig.player.open(clip("kick", ms: 2000))
    screen.release()
    screen.rig.advance(5000)
    #expect(screen.rig.take() == [])
    #expect(screen.ended == 0)
  }

  @Test func anotherModeStopsAndTheNextPressPlaysTheNewWay() {
    let screen = Screen(.oneshot, clip("kick", ms: 2000))
    screen.press()
    screen.release()
    _ = screen.rig.take()
    screen.change(to: .loop)
    #expect(screen.rig.take() == stop)
    screen.press()
    #expect(screen.rig.take() == ["motor play kick repeating", "sound play kick.wav every 2000"])
  }

  @Test func anotherClipStops() {
    let screen = Screen(.loop, clip("kick", ms: 2000))
    screen.press()
    _ = screen.rig.take()
    screen.rig.player.open(clip("rain", ms: 2000))
    #expect(screen.rig.take() == stop)
  }

  @Test func turningThePhoneIsNotLeaving() {
    let screen = Screen(.oneshot, clip("kick", ms: 2000))
    screen.press()
    screen.release()
    _ = screen.rig.take()
    screen.rig.player.open(clip("kick", ms: 2000))
    #expect(screen.rig.take() == [])
    screen.rig.advance(2000)
    #expect(screen.ended == 1)
  }
}
