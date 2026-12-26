/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

private final class Flow {
  let desk = DesktopRig()
  private(set) lazy var connect = ConnectModel(
    desk.desktop, wait: { [unowned self] ms, then in desk.after(ms, then) })

  init(begun: Bool = true) {
    if begun {
      connect.begin()
      connect.proceed()
    }
  }
}

private let studio = DesktopRig.computer

struct ConnectModelTests {
  @Test func nothingTouchesTheNetworkBeforeTheExplanationIsPassed() {
    let flow = Flow(begun: false)
    flow.connect.begin()
    #expect(flow.connect.step == .intro && !flow.desk.isLooking && flow.desk.links.isEmpty)
    flow.connect.proceed()
    #expect(flow.connect.step == .searching && flow.desk.isLooking)
  }

  @Test func aComputerFoundIsListedAndOneNeverFoundIsSaid() {
    let flow = Flow()
    flow.desk.advance(Timing.searchMs - 1)
    #expect(flow.connect.step == .searching)
    flow.desk.advance(1)
    #expect(flow.connect.step == .none)
    flow.connect.look()
    #expect(flow.connect.step == .searching)
    flow.desk.onFound?(studio)
    flow.desk.advance(Timing.searchMs)
    #expect(flow.connect.step == .found([studio]))
  }

  @Test func anEarlierSearchDoesNotEndTheNextOne() {
    let flow = Flow()
    flow.desk.advance(Timing.searchMs - 100)
    flow.connect.look()
    flow.desk.advance(200)
    #expect(flow.connect.step == .searching)
  }

  @Test func aWrongCodeCanBeTypedAgainAtOnce() {
    let flow = Flow()
    flow.connect.connect(to: studio)
    #expect(flow.connect.step == .connecting(studio))
    flow.desk.emit("auth_required")
    #expect(flow.connect.step == .code(studio, wrong: false))
    flow.connect.code = "0000"
    flow.connect.submit()
    #expect(flow.connect.code.isEmpty)
    flow.desk.emit("auth_request", ["status": "error"])
    #expect(flow.connect.step == .code(studio, wrong: true))
    flow.connect.code = "1234"
    flow.connect.submit()
    #expect(flow.desk.link.take().suffix(2) == ["auth_request 0000", "auth_request 1234"])
    flow.desk.emit("auth_granted")
    #expect(flow.connect.step == .done)
  }

  @Test(arguments: [("12 34", "1234"), ("Code: 4827.", "4827"), ("123456", "1234"), ("١٢", "")])
  func aPastedCodeIsTaken(_ pasted: String, _ code: String) {
    let flow = Flow()
    flow.connect.code = pasted
    #expect(flow.connect.code == code)
  }

  @Test func anIncompleteCodeIsNotSent() {
    let flow = Flow()
    flow.connect.connect(to: studio)
    flow.desk.emit("auth_required")
    flow.connect.code = "12"
    flow.connect.submit()
    #expect(flow.desk.link.take().isEmpty && flow.connect.code == "12")
  }

  @Test(arguments: [
    ("", AddressError.empty), ("studio:0", .port), ("192.168.1", .ipv4),
    ("http://studio", .form), ("studio.example.com", .domain),
  ])
  func aWrongAddressKeepsWhatWasTypedAndSaysWhatIsWrong(_ typed: String, _ error: AddressError) {
    let flow = Flow()
    flow.connect.typeAddress()
    #expect(flow.connect.step == .address && !flow.desk.isLooking)
    flow.connect.address = typed
    flow.connect.connectTyped()
    #expect(flow.connect.step == .address && flow.connect.problem == .typed(error))
    #expect(flow.connect.address == typed && flow.desk.links.isEmpty)
    flow.connect.address = typed + "x"
    #expect(flow.connect.problem == nil, "said about what stood there")
  }

  @Test func anAddressWhereNothingAnswersIsSaidAtTheField() {
    let flow = Flow()
    flow.connect.typeAddress()
    flow.connect.address = "studio"
    flow.connect.connectTyped()
    #expect(flow.connect.step == .connecting(studio))
    flow.desk.close()
    #expect(flow.connect.step == .address && flow.connect.problem == .unanswered)
    #expect(flow.connect.address == "studio")
    flow.connect.connectTyped()
    #expect(flow.desk.links.count == 2 && flow.connect.problem == nil)
  }

  @Test func aFoundComputerThatDoesNotAnswerHasItsOwnScreen() {
    let flow = Flow()
    flow.desk.onFound?(studio)
    flow.connect.connect(to: studio)
    flow.desk.close()
    #expect(flow.connect.step == .unreachable(studio))
    flow.connect.back()
    #expect(flow.connect.step == .searching && flow.desk.isLooking)
  }

  @Test func aRefusalLeadsToTheSettingsAndNotToTyping() {
    let flow = Flow()
    flow.desk.isRefused = true
    flow.connect.typeAddress()
    flow.connect.address = "studio"
    flow.connect.connectTyped()
    flow.desk.close()
    #expect(flow.connect.step == .refused(studio))
  }

  @Test func leavingTheWayInStopsLookingAndTrying() {
    let flow = Flow()
    flow.connect.close()
    #expect(!flow.desk.isLooking && flow.desk.desktop.state == .idle)
    flow.connect.begin()
    flow.connect.proceed()
    flow.connect.connect(to: studio)
    flow.connect.close()
    #expect(flow.desk.links.count == 1 && !flow.desk.link.isOpen)
    flow.desk.advance(Timing.connectMs)
    #expect(flow.desk.desktop.state == .disconnected(studio))
  }

  @Test func aPairedPhoneIsNotExplainedToAgain() {
    let flow = Flow()
    flow.connect.connect(to: studio)
    flow.desk.emit("auth_granted")
    flow.desk.desktop.disconnect()
    flow.connect.begin()
    #expect(flow.connect.step == .searching && flow.desk.isLooking)
  }

  @Test func theAddressCanBeTypedWhileThePairedComputerIsBeingTried() {
    let flow = Flow()
    flow.connect.connect(to: studio)
    flow.desk.emit("auth_granted")
    flow.desk.desktop.disconnect()
    flow.connect.begin()
    flow.connect.connect(to: studio)
    #expect(flow.connect.step == .connecting(studio))
    flow.connect.typeAddress()
    #expect(flow.connect.step == .address && !flow.desk.link.isOpen)
  }

  @Test func anEditedAddressGivesUpTheAttemptThatGotNoAnswer() {
    let flow = Flow()
    flow.connect.typeAddress()
    flow.connect.address = "studio"
    flow.connect.connectTyped()
    flow.desk.close()
    flow.connect.address = "studio2"
    #expect(flow.connect.problem == nil && flow.connect.step == .address)
    flow.desk.desktop.wake()
    #expect(flow.desk.links.count == 1)
  }

  private func lostPairedPhone(_ ids: [String]?) -> Flow {
    let flow = Flow()
    flow.desk.connect(ids ?? [])
    if ids == nil { flow.desk.emit("project_close") }
    flow.desk.close()
    return flow
  }

  @Test func theAddressCanBeTypedInPlaceOfALostConnection() {
    for ids in [["a"], nil] {
      let flow = lostPairedPhone(ids)
      flow.connect.typeAddress()
      #expect(flow.connect.step == .address)
      let links = flow.desk.links.count
      flow.desk.advance(Timing.longestRetryMs)
      #expect(flow.desk.links.count == links, "nothing is tried behind the field")
    }
  }

  @Test func aPairedComputerThatWasNotThereYetGivesNoAnswer() {
    #expect(lostPairedPhone(["a"]).connect.step == .lost(studio))
    #expect(lostPairedPhone(nil).connect.step == .unreachable(studio))
  }

  @Test func anotherComputerCanBeLookedForWhileThePairedOneIsAway() {
    let flow = lostPairedPhone(nil)
    flow.connect.begin()
    #expect(flow.connect.step == .searching && flow.desk.isLooking)
    let links = flow.desk.links.count
    flow.desk.advance(Timing.longestRetryMs)
    #expect(flow.desk.links.count == links)
    flow.connect.close()
    #expect(flow.desk.links.count == links + 1, "the paired computer is still wanted")
  }

  @Test func closingTheSearchDoesNotConnectAPhoneThatWasDisconnected() {
    // Before the desktop is made, which the first tap does.
    let flow = Flow(begun: false)
    flow.desk.memory = UserDefaults(suiteName: "connect-\(UUID().uuidString)")
    flow.desk.connect(["a"])
    flow.desk.desktop.disconnect()
    let links = flow.desk.links.count
    flow.connect.begin()
    flow.connect.close()
    #expect(flow.desk.links.count == links)
  }

  @Test func theCodeAskedForAgainIsShownAtOnce() {
    let flow = Flow()
    flow.connect.connect(to: studio)
    flow.desk.emit("auth_granted")
    flow.desk.close()
    flow.desk.advance(Timing.firstRetryMs)
    flow.desk.emit("auth_required")
    flow.connect.begin()
    #expect(flow.connect.step == .code(studio, wrong: false))
    flow.connect.close()
    #expect(flow.desk.link.isOpen, "a paired computer is not given up by closing")
  }
}
