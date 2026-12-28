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

/// A computer whose address was typed is called by it until the desktop says its name.
struct TypedComputerTests {
  private let typed = Computer(name: "192.168.1.20", host: "192.168.1.20", port: 9999)

  /// Connected to `computer`, whose project says it is called `hostname`.
  private func connected(
    to computer: Computer, hostname: Any?, keeping defaults: UserDefaults = fresh()
  ) -> DesktopRig {
    let rig = phone(defaults)
    rig.desktop.connect(to: computer)
    rig.emit("auth_granted")
    var project = DesktopRig.project(["a"])
    project["hostname"] = hostname
    rig.emit("current_project", project)
    return rig
  }

  @Test func itTakesTheNameTheDesktopSaysAndRemembersIt() {
    let defaults = fresh()
    let rig = connected(to: typed, hostname: "studio.local", keeping: defaults)
    let named = Computer(name: "studio.local", host: typed.host, port: typed.port)
    #expect(rig.desktop.state == .connected(named) && rig.desktop.paired == named)
    #expect(phone(defaults).desktop.paired == named)
  }

  @Test func itIsStillTriedAgainWhenTheConnectionDrops() {
    let rig = connected(to: typed, hostname: "studio.local")
    rig.close()
    let named = Computer(name: "studio.local", host: typed.host, port: typed.port)
    #expect(rig.desktop.state == .lost(named))
    rig.advance(Timing.firstRetryMs)
    #expect(rig.links.count == 2 && rig.link.isOpen)
  }

  @Test func typingItsAddressAgainMeansThePairedComputer() throws {
    let rig = connected(to: typed, hostname: "studio.local")
    rig.desktop.disconnect()
    try rig.desktop.connect(address: typed.host)
    #expect(rig.desktop.state.computer?.name == "studio.local")
    rig.close()
    #expect(rig.desktop.state == .lost(rig.desktop.paired!), "as the paired one is")

    rig.desktop.disconnect()
    try rig.desktop.connect(address: "\(typed.host):19120")
    #expect(rig.desktop.state.computer?.name == typed.host, "another port is another computer")
  }

  @Test func theNameTheDesktopSaysReplacesAnOlderOne() {
    let old = Computer(name: "Studio A", host: "192.168.1.20", port: 9999)
    let named = Computer(name: "Studio B", host: old.host, port: old.port)
    let rig = connected(to: old, hostname: "Studio B")
    #expect(rig.desktop.state == .connected(named) && rig.desktop.paired == named)
  }

  @Test func withoutAUsableNameTheAddressStays() {
    let long = String(repeating: "a", count: Limits.text + 1)
    for hostname: Any? in [nil, "", long, 7] {
      let rig = connected(to: typed, hostname: hostname)
      #expect(rig.desktop.state == .connected(typed) && rig.desktop.paired == typed)
    }
  }
}
