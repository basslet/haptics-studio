/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

/// Every state of the connection, with a recorded socket.
struct DesktopStateTests {
  private let computer = DesktopRig.computer
  private let rig = DesktopRig()
  private var desktop: Desktop { rig.desktop }

  @Test func looksAndListsWhatItFinds() {
    #expect(desktop.state == .idle)
    desktop.look()
    #expect(desktop.state == .looking([]))
    #expect(rig.isLooking)
    rig.onFound?(computer)
    rig.onFound?(computer)
    #expect(desktop.state == .looking([computer]))
    desktop.stopLooking()
    #expect(desktop.state == .idle)
    #expect(!rig.isLooking)
  }

  @Test func pairsWithACodeAfterAWrongOne() {
    desktop.look()
    desktop.connect(to: computer)
    #expect(desktop.state == .connecting(computer))
    #expect(!rig.isLooking)
    #expect(rig.link.isOpen)
    rig.emit("auth_required")
    #expect(desktop.state == .codeAsked(computer))
    // A person types: no timeout.
    rig.advance(600_000)
    #expect(desktop.state == .codeAsked(computer))
    desktop.send(code: "0000")
    rig.emit("auth_request", DesktopRig.reply("authError"))
    #expect(desktop.state == .codeWrong(computer))
    desktop.send(code: "1111")
    // The answer to it is to be seen, too.
    #expect(desktop.state == .codeAsked(computer))
    rig.emit("auth_request", DesktopRig.reply("authError"))
    #expect(desktop.state == .codeWrong(computer))
    desktop.send(code: "1234")
    rig.emit("auth_request", DesktopRig.reply("authOk"))
    #expect(desktop.state == .connected(computer))
    #expect(
      rig.link.take() == [
        "auth_request 0000", "auth_request 1111", "auth_request 1234", "current_project",
      ])
  }

  @Test func aKnownPhoneNeedsNoCodeAndAsksForTheProjectUntilItComes() {
    desktop.connect(to: computer)
    rig.emit("auth_granted")
    #expect(desktop.state == .connected(computer))
    #expect(rig.link.take() == ["current_project"])
    rig.advance(Timing.replyMs)
    #expect(rig.link.take() == ["current_project"])
    rig.emit("current_project", DesktopRig.project([]))
    rig.advance(10 * Timing.replyMs)
    #expect(rig.link.take() == [])
  }

  @Test func anOlderDesktopIsNamed() {
    rig.connect(["a"], older: true)
    #expect(desktop.state == .older(computer))
  }

  @Test func nobodyAnsweringIsUnreachableAndIsNotTriedAgain() {
    desktop.connect(to: computer)
    rig.advance(Timing.connectMs)
    #expect(desktop.state == .unreachable(computer))
    rig.advance(600_000)
    #expect(rig.links.count == 1)
    #expect(!rig.link.isOpen)
  }

  @Test func aSystemThatKeepsTheAppOffTheNetworkIsRefused() {
    rig.isRefused = true
    desktop.connect(to: computer)
    rig.close()
    #expect(desktop.state == .refused(computer))
    // Back from the settings.
    desktop.wake()
    #expect(desktop.state == .connecting(computer))
    #expect(rig.links.count == 2)
  }

  @Test func aConnectionLostToARefusalKeepsTheClips() {
    rig.connect(["a"])
    rig.answer("a")
    rig.isRefused = true
    rig.close()
    #expect(desktop.state == .refused(computer))
    #expect(desktop.clips["a"] != nil)
    rig.advance(600_000)
    #expect(rig.links.count == 1)
    desktop.wake()
    #expect(rig.links.count == 2)
    #expect(desktop.clips["a"] != nil)
  }

  @Test func aLostConnectionKeepsTheClipsAndIsTriedWithGrowingPauses() {
    rig.connect(["a"])
    rig.answer("a")
    rig.close()
    #expect(desktop.state == .lost(computer))
    #expect(desktop.clips["a"] != nil)
    var pauses: [Int] = []
    var waited = 0
    var count = rig.links.count
    while pauses.count < 7 {
      rig.advance(500)
      waited += 500
      if rig.links.count > count {
        pauses.append(waited)
        rig.close()
        (count, waited) = (rig.links.count, 0)
        #expect(desktop.state == .lost(computer))
      }
    }
    #expect(pauses == [1000, 2000, 4000, 8000, 16000, 30000, 30000])
  }

  @Test func itTriesAtOnceWhenItWakesAndTheNewConnectionCounts() {
    rig.connect(["a"])
    rig.close()
    desktop.wake()
    #expect(rig.links.count == 2)
    #expect(desktop.state == .lost(computer))
    rig.emit("auth_granted")
    #expect(desktop.state == .connected(computer))
    rig.advance(600_000)
    #expect(rig.links.count == 2)
  }

  @Test func aDesktopThatForgotThePhoneAsksForTheCodeAgain() {
    rig.connect(["a"])
    rig.close()
    desktop.wake()
    rig.emit("auth_required")
    #expect(desktop.state == .codeAsked(computer))
  }

  @Test func itKeepsTryingWhenTheLineDropsWhileTheCodeIsAskedAgain() {
    rig.connect(["a"])
    rig.close()
    desktop.wake()
    rig.emit("auth_required")
    rig.close()
    #expect(desktop.state == .lost(computer))
    rig.advance(Timing.longestRetryMs)
    #expect(rig.links.count > 2)
  }

  @Test func aDesktopWithoutAProjectIsStillHeard() {
    desktop.connect(to: computer)
    rig.emit("auth_granted")
    rig.emit("current_project", DesktopRig.project([], id: "", older: true))
    #expect(desktop.state == .older(computer))
    #expect(desktop.project?.clips == [])
  }

  @Test func disconnectRemovesTheClipsAndStopsTrying() {
    rig.connect(["a"])
    rig.answer("a")
    #expect(rig.cachedFiles.count == 1)
    rig.close()
    desktop.disconnect()
    #expect(desktop.state == .disconnected(computer))
    #expect(desktop.clips.isEmpty)
    #expect(desktop.project == nil)
    #expect(rig.cachedFiles == [])
    desktop.wake()
    rig.advance(600_000)
    #expect(rig.links.count == 1)
  }

  @Test func anotherComputerStartsWithoutTheClipsOfTheLast() {
    rig.connect(["a"])
    rig.answer("a")
    desktop.connect(to: Computer(name: "other", host: "other", port: 9999))
    #expect(desktop.clips.isEmpty)
    #expect(desktop.project == nil)
  }

  @Test func lookingDoesNotEndAConnection() {
    rig.connect(["a"])
    desktop.look()
    #expect(desktop.state == .connected(computer))
  }

  @Test func aTypedAddressConnects() throws {
    try desktop.connect(address: "192.168.1.20:19120")
    #expect(desktop.state.computer?.host == "192.168.1.20")
    #expect(desktop.state.computer?.port == 19120)
    #expect(throws: AddressError.domain) { try desktop.connect(address: "example.com") }
  }

  @Test func theDeviceIdIsMadeOnceAndKept() throws {
    let defaults = try #require(UserDefaults(suiteName: UUID().uuidString))
    let first = Desktop.params(defaults)
    #expect(UUID(uuidString: first["deviceId"] ?? "") != nil)
    #expect(Desktop.params(defaults)["deviceId"] == first["deviceId"])
    #expect(first["protocol"] == "2")
    #expect(first["name"]?.isEmpty == false && first["model"]?.isEmpty == false)
  }
}
