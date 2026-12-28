/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

/// What `Desktop` does when a computer is away, comes back, or is left.
struct ReturnTests {
  private let rig = DesktopRig()
  private let computer = DesktopRig.computer
  private var desktop: Desktop { rig.desktop }

  /// Let in once, then disconnected by the person.
  private func pairAndDisconnect() {
    rig.connect(["a"])
    desktop.disconnect()
  }

  @Test func aPairedComputerThatDoesNotAnswerIsTriedAgainWhoeverStartedIt() {
    pairAndDisconnect()
    desktop.connect(to: computer)
    rig.advance(Timing.connectMs)
    #expect(desktop.state == .lost(computer))
    rig.advance(Timing.firstRetryMs)
    #expect(rig.links.count == 3 && rig.link.isOpen)
  }

  @Test func aComputerThatNeverLetThePhoneInIsTriedAgainOnlyOnWake() {
    desktop.connect(to: computer)
    rig.close()
    rig.advance(600_000)
    #expect(rig.links.count == 1)
    desktop.wake()
    #expect(desktop.state == .connecting(computer) && rig.links.count == 2)
  }

  @Test func allowedWithTheComputerStillOffItKeepsTrying() {
    pairAndDisconnect()
    rig.isRefused = true
    desktop.connect(to: computer)
    rig.close()
    #expect(desktop.state == .refused(computer))
    rig.isRefused = false
    desktop.wake()
    rig.close()
    #expect(desktop.state == .lost(computer))
    let links = rig.links.count
    rig.advance(Timing.firstRetryMs)
    #expect(rig.links.count == links + 1)
  }

  private enum Way: CaseIterable { case cancel, look, refusedThenWoken }

  @Test(arguments: [false, true])
  func leavingAnAttemptPutsBackWhetherThePersonHadDisconnected(_ disconnected: Bool) {
    for way in Way.allCases {
      let defaults = UserDefaults(suiteName: "return-\(UUID().uuidString)")!
      let memory = PairedComputer(defaults: defaults)
      let rig = DesktopRig()
      rig.memory = defaults
      rig.connect(["a"])
      if disconnected { rig.desktop.disconnect() } else { rig.close() }
      rig.isRefused = way == .refusedThenWoken
      rig.desktop.connect(to: computer)
      #expect(!memory.isOff, "a Connect that is not left counts")
      rig.close()
      // A second start of the same attempt must not forget what stood before the first.
      if way == .refusedThenWoken { rig.desktop.wake() }
      if way == .look { rig.desktop.look() } else { rig.desktop.cancel() }
      #expect(memory.isOff == disconnected, "\(way)")
    }
  }

  @Test func theWayInIsLeftToAnotherComputerAsWell() {
    let defaults = UserDefaults(suiteName: "return-\(UUID().uuidString)")!
    rig.memory = defaults
    pairAndDisconnect()
    desktop.connect(to: computer)
    desktop.connect(to: Computer(name: "other", host: "other", port: 9999))
    #expect(PairedComputer(defaults: defaults).isOff)
  }

  @Test func aCodeThatGetsNoAnswerEndsInNoAnswer() {
    desktop.connect(to: computer)
    rig.emit("auth_required")
    desktop.send(code: "1234")
    rig.advance(Timing.replyMs - 1)
    #expect(desktop.state == .codeAsked(computer))
    rig.advance(1)
    #expect(desktop.state == .unreachable(computer) && !rig.link.isOpen)
  }

  @Test func aCodeThatWasAnsweredDoesNotTimeOut() {
    desktop.connect(to: computer)
    rig.emit("auth_required")
    desktop.send(code: "1111")
    rig.emit("auth_request", ["status": "error"])
    rig.advance(Timing.replyMs - 1)
    desktop.send(code: "2222")
    rig.advance(1)
    #expect(desktop.state == .codeAsked(computer), "the first code's time is over")
    rig.emit("auth_request", ["status": "error"])
    rig.advance(600_000)
    #expect(desktop.state == .codeWrong(computer))
  }

  @Test func aClipPickedWhileTheConnectionIsAwayIsOpenedWhenItReturns() {
    rig.connect(["a", "b", "c"])
    rig.close()
    desktop.pick("c")
    desktop.wake()
    rig.emit("auth_granted")
    _ = rig.link.take()
    rig.emit("current_project", DesktopRig.project(["a", "b", "c"], current: "a"))
    #expect(desktop.openID == "c")
    #expect(rig.link.take().contains("set_current_clip c"))
    rig.emit("current_clip", ["currentClipId": "c"])
    #expect(desktop.openID == "c")
  }

  @Test func aPickThatWasNotReportedBackBeforeTheLossIsSentAgain() {
    rig.connect(["a", "b"])
    desktop.pick("b")
    rig.close()
    desktop.wake()
    rig.emit("auth_granted")
    rig.emit("current_project", DesktopRig.project(["a", "b"], current: "a"))
    #expect(desktop.openID == "b" && rig.link.take().contains("set_current_clip b"))
  }

  @Test func aPickWhileAwayIsDroppedWhenItsClipIsGoneOrALaterOneWasSent() {
    rig.connect(["a", "b", "c"])
    rig.close()
    desktop.pick("c")
    desktop.wake()
    rig.emit("auth_granted")
    desktop.pick("b")
    _ = rig.link.take()
    rig.emit("current_project", DesktopRig.project(["a", "b", "c"], current: "b"))
    #expect(desktop.openID == "b" && !rig.link.take().contains("set_current_clip c"))
    rig.close()
    desktop.pick("c")
    desktop.wake()
    rig.emit("auth_granted")
    rig.emit("current_project", DesktopRig.project(["a", "b"], current: "a"))
    #expect(desktop.openID == "a" && !rig.link.take().contains("set_current_clip c"))
  }

  @Test func twoComputersOfOneNameAreBothListed() {
    let other = Computer(name: computer.name, host: "192.168.1.30", port: 9999)
    desktop.look()
    rig.onFound?(computer)
    rig.onFound?(other)
    rig.onFound?(other)
    #expect(desktop.state == .looking([computer, other]))
  }

  @Test func theSearchStartsAgainWhenTheAppComesBack() {
    desktop.look()
    desktop.wake()
    #expect(rig.starts == 2 && rig.isLooking && desktop.state == .looking([]))
  }

  @Test(arguments: [true, false])
  func aDesktopWithNoProjectOpenIsNotAnEmptyProject(_ closed: Bool) {
    if closed {
      rig.connect(["a"])
      #expect(!desktop.hasNoProject)
      rig.emit("project_close")
    } else {
      desktop.connect(to: computer)
      rig.emit("auth_granted")
      #expect(!desktop.hasNoProject, "not before the desktop has answered")
      var empty = DesktopRig.project([], id: "")
      empty["name"] = ""
      rig.emit("current_project", empty)
    }
    #expect(desktop.hasNoProject && desktop.project == nil && desktop.state.isConnected)
    rig.emit("current_project", DesktopRig.project(["a"]))
    #expect(!desktop.hasNoProject && desktop.project != nil)
  }
}
