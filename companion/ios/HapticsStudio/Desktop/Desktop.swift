/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Observation

/// The connection to the desktop, its project and the project's clips. A clip is in `clips`
/// only when all of it is on the phone. `DesktopProject.swift` holds what the project does.
@Observable final class Desktop {
  struct Change: Equatable {
    var clipID, name: String
    var at: Date
  }

  private(set) var state = ConnectionState.idle
  var project: Message.ProjectData?
  var clips: [String: RenderedClip] = [:]
  /// The clip the desktop has open, or the one picked here.
  var openID: String?
  var lastChange: Change?
  /// Clips of which a piece or an edit could not be loaded.
  var failedClips: Set<String> = []
  @ObservationIgnored var renderingLimit = Limits.renderings
  /// A clip is new or changed: hand it to `Player.update`.
  @ObservationIgnored var onClip: ((RenderedClip) -> Void)?
  @ObservationIgnored var onTestPattern: (() -> Void)?

  typealias MakeLink = (Computer) -> any Link
  /// Reports whether the system keeps the app off the local network.
  typealias Refusal = (Computer, @escaping @MainActor (Bool) -> Void) -> Void

  @ObservationIgnored let cache: ClipCache
  @ObservationIgnored let fetcher: Fetcher
  @ObservationIgnored let wait: Player.Wait
  @ObservationIgnored let now: () -> Date
  /// Picks the desktop has not reported back yet.
  @ObservationIgnored var picks: [String] = []
  /// The last choice of the desktop that was not followed because of them.
  @ObservationIgnored var passedOver: String?
  @ObservationIgnored var pickNumber = 0
  /// Bytes of the renderings held, by clip.
  @ObservationIgnored var weights: [String: Int] = [:]
  @ObservationIgnored private(set) var link: (any Link)?
  @ObservationIgnored private let makeLink: MakeLink
  @ObservationIgnored private let finder: any Finder
  @ObservationIgnored private let refusal: Refusal
  /// Counts the attempts, retries and project requests, so that an old timer does nothing.
  @ObservationIgnored private var attempts = 0
  @ObservationIgnored private var retries = 0

  init(
    finder: any Finder, cache: ClipCache, makeLink: @escaping MakeLink,
    refusal: @escaping Refusal, wait: @escaping Player.Wait = Player.sleep,
    now: @escaping () -> Date = Date.init
  ) {
    self.finder = finder
    self.cache = cache
    self.makeLink = makeLink
    self.refusal = refusal
    self.wait = wait
    self.now = now
    fetcher = Fetcher(wait: wait)
    fetcher.send = { [weak self] in self?.link?.send($0, $1) }
    fetcher.order = { [weak self] in self?.interest() ?? [] }
    fetcher.onFetched = { [weak self] in self?.hold($0) ?? true }
    fetcher.onFailed = { [weak self] in self?.failedClips = $0 }
    finder.onFound = { [weak self] in self?.found($0) }
  }

  /// Only while not connected.
  func look() {
    switch state {
    case .connected, .older, .lost: return
    default: break
    }
    drop()
    state = .looking([])
    finder.start()
  }

  func stopLooking() {
    finder.stop()
    if case .looking = state { state = .idle }
  }

  func connect(to computer: Computer) {
    finder.stop()
    drop()
    if state.computer != computer { removeProject() }
    state = .connecting(computer)
    retries = 0
    open(computer)
  }

  func connect(address: String) throws(AddressError) {
    connect(to: try Address.parse(address))
  }

  func send(code: String) {
    switch state {
    case .codeAsked(let computer), .codeWrong(let computer):
      // So that a second wrong code is seen.
      state = .codeAsked(computer)
      link?.send("auth_request", ["authCode": code])
    default: break
    }
  }

  /// By the person: the project's clips go and nothing is tried again.
  func disconnect() {
    finder.stop()
    drop()
    removeProject()
    state = state.computer.map { .disconnected($0) } ?? .idle
  }

  /// The app came to the front or the network is back.
  func wake() {
    switch state {
    case .lost(let computer):
      open(computer)
    case .refused(let computer):
      connect(to: computer)
    default:
      break
    }
  }

  private func found(_ computer: Computer) {
    guard case .looking(var computers) = state else { return }
    if let index = computers.firstIndex(where: { $0.name == computer.name }) {
      computers[index] = computer
    } else if computers.count < Limits.computers {
      computers.append(computer)
    }
    if state != .looking(computers) { state = .looking(computers) }
  }

  /// Ends the running connection and every timer about it.
  private func drop() {
    attempts += 1
    link?.onEvent = nil
    link?.close()
    link = nil
    picks = []
    passedOver = nil
    fetcher.reset()
  }

  private func open(_ computer: Computer) {
    drop()
    let link = makeLink(computer)
    self.link = link
    link.onEvent = { [weak self] in self?.handle($0, from: computer) }
    let attempt = attempts
    wait(Timing.connectMs) { [weak self] in
      guard let self, attempt == attempts else { return }
      failed(computer)
    }
    link.open()
  }

  private func failed(_ computer: Computer) {
    drop()
    // With a project on the phone, the connection was there once: it is lost, not unreachable.
    if state.isConnected || state == .lost(computer) || project != nil {
      state = .lost(computer)
      retry(computer)
      askWhether(refused: computer)
      return
    }
    switch state {
    case .connecting, .codeAsked, .codeWrong:
      state = .unreachable(computer)
      askWhether(refused: computer)
    default:
      break
    }
  }

  /// A refusal is its own state, as it leads to the settings.
  private func askWhether(refused computer: Computer) {
    let now = state
    refusal(computer) { [weak self] refused in
      if refused, self?.state == now { self?.state = .refused(computer) }
    }
  }

  /// With growing pauses.
  private func retry(_ computer: Computer) {
    let pause = min(Timing.firstRetryMs << min(retries, 16), Timing.longestRetryMs)
    retries += 1
    let attempt = attempts
    wait(pause) { [weak self] in
      guard let self, attempt == attempts, state == .lost(computer) else { return }
      open(computer)
    }
  }

  private func handle(_ event: LinkEvent, from computer: Computer) {
    guard case .message(let name, let payload) = event else {
      failed(computer)
      return
    }
    guard let message = Message.read(name, payload) else { return }
    switch message {
    case .authRequired:
      // The desktop waits for a person: no timeout from here.
      attempts += 1
      state = .codeAsked(computer)
    case .authGranted, .authResult(ok: true):
      attempts += 1
      retries = 0
      state = .connected(computer)
      askProject(tries: Timing.tries)
    case .authResult:
      // Only an answer to a code means anything.
      if case .codeAsked = state { state = .codeWrong(computer) }
    default:
      // Nothing of a project is taken from a desktop that has not let the phone in.
      if state.isConnected { take(message, from: computer) }
    }
  }

  private func askProject(tries: Int) {
    attempts += 1
    link?.send("current_project", nil)
    let attempt = attempts
    wait(Timing.replyMs) { [weak self] in
      guard let self, attempt == attempts, tries > 1 else { return }
      askProject(tries: tries - 1)
    }
  }

  /// The project is here: stop asking for it, and say whether the desktop is older.
  func received(older: Bool, from computer: Computer) {
    attempts += 1
    state = older ? .older(computer) : .connected(computer)
  }
}
