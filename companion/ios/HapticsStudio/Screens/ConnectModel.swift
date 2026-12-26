/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Observation

/// Where a person stands on the way to a computer. Which screen that is follows from the page
/// asked for and the state of `Desktop`.
@Observable final class ConnectModel {
  enum Step: Equatable {
    case intro
    case searching
    case none
    case address
    case done
    case found([Computer])
    case connecting(Computer)
    case code(Computer, wrong: Bool)
    case lost(Computer)
    case refused(Computer)
    case unreachable(Computer)
  }
  /// What is wrong with the address in the field.
  enum Problem: Equatable {
    case typed(AddressError)
    case unanswered
  }
  private enum Page { case intro, find, address }

  private let desktop: Desktop
  @ObservationIgnored private let wait: Player.Wait
  private var page = Page.intro
  private var error: AddressError?
  private var searchedLong = false
  @ObservationIgnored private var searches = 0

  /// As typed, kept when it is wrong.
  var address = "" {
    didSet {
      guard address != oldValue else { return }
      error = nil
      // What got no answer is not tried again while another address is typed.
      if page == .address, problem == .unanswered { desktop.cancel() }
    }
  }
  /// Four digits, also out of a pasted text.
  var code = "" {
    didSet {
      let digits = String(code.filter { $0.isASCII && $0.isNumber }.prefix(4))
      if code != digits { code = digits }
    }
  }

  init(_ desktop: Desktop, wait: @escaping Player.Wait = Player.sleep) {
    self.desktop = desktop
    self.wait = wait
  }

  var step: Step {
    if page == .intro { return .intro }
    switch desktop.state {
    case .idle, .disconnected: return page == .address ? .address : .searching
    case .looking(let found):
      if page == .address { return .address }
      if !found.isEmpty { return .found(found) }
      return searchedLong ? .none : .searching
    case .connecting(let computer): return .connecting(computer)
    case .codeAsked(let computer): return .code(computer, wrong: false)
    case .codeWrong(let computer): return .code(computer, wrong: true)
    case .connected, .older: return .done
    case .lost(let computer):
      // Without clips of it, the computer was not there yet.
      if desktop.project != nil { return .lost(computer) }
      return page == .address ? .address : .unreachable(computer)
    case .refused(let computer): return .refused(computer)
    case .unreachable(let computer):
      return page == .address ? .address : .unreachable(computer)
    }
  }

  var problem: Problem? {
    if let error { return .typed(error) }
    guard page == .address else { return nil }
    switch desktop.state {
    case .unreachable: return .unanswered
    case .lost where desktop.project == nil: return .unanswered
    default: return nil
    }
  }

  /// The person asked for a computer. Only a phone that was never let in is explained to.
  func begin() {
    code = ""
    error = nil
    switch desktop.state {
    case .codeAsked, .codeWrong, .refused: page = .find
    default:
      page = desktop.paired == nil ? .intro : .find
      if page == .find { look() }
    }
  }

  /// Past the explanation: from here on the network is touched.
  func proceed() {
    page = .find
    look()
  }

  func look() {
    page = .find
    searchedLong = false
    searches += 1
    let search = searches
    desktop.look()
    wait(Timing.searchMs) { [weak self] in
      if let self, search == searches { searchedLong = true }
    }
  }

  func connect(to computer: Computer) {
    code = ""
    desktop.connect(to: computer)
  }

  func typeAddress() {
    page = .address
    stopTrying()
  }

  /// Ends the search and the attempt that runs.
  private func stopTrying() {
    desktop.stopLooking()
    switch desktop.state {
    case .connecting, .codeAsked, .codeWrong, .refused, .unreachable, .lost: desktop.cancel()
    case .idle, .looking, .connected, .older, .disconnected: break
    }
  }

  func connectTyped() {
    error = nil
    code = ""
    do { try desktop.connect(address: address) } catch { self.error = error }
  }

  func submit() {
    guard code.count == 4 else { return }
    desktop.send(code: code)
    // Ready for the next try.
    code = ""
  }

  /// One step back: to the address if it was typed, else to the computers.
  func back() {
    if page == .address, desktop.state.isAttempt {
      stopTrying()
    } else {
      look()
    }
  }

  /// The way in was left. A paired computer stays wanted.
  func close() {
    searches += 1
    if desktop.state.computer == desktop.paired, desktop.paired != nil {
      desktop.stopLooking()
    } else {
      stopTrying()
    }
    desktop.resume()
    page = .intro
  }
}

extension ConnectionState {
  /// On the way in, not yet or not at all there.
  fileprivate var isAttempt: Bool {
    switch self {
    case .connecting, .codeAsked, .codeWrong, .refused, .unreachable: true
    case .idle, .looking, .connected, .older, .lost, .disconnected: false
    }
  }
}
