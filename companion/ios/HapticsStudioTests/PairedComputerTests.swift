/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

/// A desktop whose phone keeps what it keeps over a restart.
private func phone(_ defaults: UserDefaults) -> DesktopRig {
  let rig = DesktopRig()
  rig.memory = defaults
  return rig
}

private func fresh() -> UserDefaults { UserDefaults(suiteName: "paired-\(UUID().uuidString)")! }

struct PairedComputerTests {
  private let computer = DesktopRig.computer

  @Test func aComputerIsRememberedOnceItHasLetThePhoneIn() {
    let defaults = fresh()
    let first = phone(defaults)
    first.desktop.connect(to: computer)
    first.emit("auth_required")
    #expect(first.desktop.paired == nil)
    first.emit("auth_granted")
    #expect(first.desktop.paired == computer)
    let kept = defaults.dictionary(forKey: "computer") ?? [:]
    #expect(Set(kept.keys) == ["name", "host", "port"], "nothing else")
  }

  @Test func afterARestartThePhoneConnectsByItself() {
    let defaults = fresh()
    phone(defaults).connect(["a"])
    let next = phone(defaults)
    #expect(next.desktop.paired == computer && next.links.isEmpty, "not before it is asked")
    next.desktop.resume()
    #expect(next.desktop.state == .connecting(computer) && next.link.isOpen)
  }

  @Test func aPhoneThatWasNeverPairedTouchesNoNetworkAtStart() {
    let rig = phone(fresh())
    rig.desktop.resume()
    #expect(rig.links.isEmpty && !rig.isLooking && rig.desktop.state == .idle)
  }

  @Test func aComputerThatDoesNotAnswerAtStartIsTriedAgain() {
    let defaults = fresh()
    phone(defaults).connect(["a"])
    let next = phone(defaults)
    next.desktop.resume()
    next.close()
    #expect(next.desktop.state == .lost(computer))
    next.advance(Timing.firstRetryMs)
    #expect(next.links.count == 2 && next.link.isOpen)
  }

  @Test func aTypedComputerThatDoesNotAnswerIsNotTriedAgain() {
    let rig = phone(fresh())
    rig.desktop.connect(to: computer)
    rig.close()
    #expect(rig.desktop.state == .unreachable(computer))
    rig.advance(Timing.longestRetryMs)
    #expect(rig.links.count == 1)
  }

  @Test func disconnectHoldsOverARestartUntilThePersonConnects() {
    let defaults = fresh()
    let first = phone(defaults)
    first.connect(["a"])
    first.desktop.disconnect()
    let next = phone(defaults)
    #expect(next.desktop.state == .disconnected(computer))
    next.desktop.resume()
    #expect(next.links.isEmpty)
    next.desktop.connect(to: computer)
    #expect(phone(defaults).desktop.state == .idle, "connects by itself again")
  }

  @Test func givingUpAnAttemptChangesNothingAboutWhatTheAppDoesAtStart() {
    let other = Computer(name: "other", host: "other", port: 9999)
    for disconnected in [false, true] {
      let defaults = fresh()
      let rig = phone(defaults)
      rig.connect(["a"])
      if disconnected { rig.desktop.disconnect() }
      rig.desktop.connect(to: other)
      rig.desktop.cancel()
      #expect(!rig.link.isOpen && rig.desktop.state == .disconnected(computer))
      let next = phone(defaults)
      next.desktop.resume()
      #expect(next.links.isEmpty == disconnected, "disconnected by the person: \(disconnected)")
    }
  }

  @Test func onlyAnotherComputerTakesItsPlace() {
    let defaults = fresh()
    let rig = phone(defaults)
    rig.connect(["a"])
    rig.desktop.disconnect()
    let other = Computer(name: "other", host: "other", port: 9999)
    rig.desktop.connect(to: other)
    rig.close()
    #expect(rig.desktop.paired == computer, "one that did not let the phone in")
    rig.desktop.disconnect()
    #expect(rig.desktop.state == .disconnected(computer))
    rig.desktop.connect(to: other)
    rig.emit("auth_granted")
    #expect(rig.desktop.paired == other && phone(defaults).desktop.paired == other)
  }
}
