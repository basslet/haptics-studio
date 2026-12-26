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
  nonisolated struct Change: Equatable, Sendable {
    var clipID, name: String
    var at: Date
  }

  private(set) var state = ConnectionState.idle
  /// The computer this phone was last let in by; only another one takes its place.
  private(set) var paired: Computer?
  var project: Message.ProjectData?
  /// The desktop has said that no project is open on it.
  var hasNoProject = false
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
  @ObservationIgnored private let memory: PairedComputer
  /// What the person had said about the paired computer before the attempt to reach it that
  /// still runs.
  @ObservationIgnored private var wasOff: Bool?
  /// Picked while the desktop could not be told.
  @ObservationIgnored var pendingPick: String?
  /// Counts the attempts, retries and project requests, so that an old timer does nothing.
  @ObservationIgnored private var attempts = 0
  @ObservationIgnored private var retries = 0

  init(
    finder: any Finder, cache: ClipCache, makeLink: @escaping MakeLink,
    refusal: @escaping Refusal, wait: @escaping Player.Wait = Player.sleep,
    now: @escaping () -> Date = Date.init, memory: PairedComputer = PairedComputer(defaults: nil)
  ) {
    self.finder = finder
    self.cache = cache
    self.makeLink = makeLink
    self.refusal = refusal
    self.wait = wait
    self.now = now
    self.memory = memory
    paired = memory.computer
    fetcher = Fetcher(wait: wait)
    if memory.isOff, let paired { state = .disconnected(paired) }
    fetcher.send = { [weak self] in self?.link?.send($0, $1) }
    fetcher.order = { [weak self] in self?.interest() ?? [] }
    fetcher.onFetched = { [weak self] in self?.hold($0) ?? true }
    fetcher.onFailed = { [weak self] in self?.failedClips = $0 }
    finder.onFound = { [weak self] in self?.found($0) }
  }

  /// Only while not connected, and with no clips of a lost connection to keep.
  func look() {
    switch state {
    case .connected, .older: return
    case .lost where project != nil: return
    default: break
    }
    leave()
    drop()
    state = .looking([])
    finder.start()
  }

  func stopLooking() {
    finder.stop()
    if case .looking = state { state = .idle }
  }

  /// At the start of the app, and after the way in was left without a choice: a paired phone
  /// connects again by itself, unless the person disconnected it.
  func resume() {
    switch state {
    case .idle, .disconnected: break
    default: return
    }
    guard !memory.isOff, let paired else { return }
    connect(to: paired)
  }

  func connect(to computer: Computer) {
    if computer == paired {
      wasOff = wasOff ?? memory.isOff
      memory.isOff = false
    } else {
      leave()
    }
    finder.stop()
    drop()
    if state.computer != computer { removeProject() }
    state = .connecting(computer)
    retries = 0
    open(computer)
  }

  func connect(address: String) throws(AddressError) {
    let typed = try Address.parse(address)
    // The paired computer may go by the desktop's name, not by what is typed.
    let known = paired.flatMap { $0.host == typed.host && $0.port == typed.port ? $0 : nil }
    connect(to: known ?? typed)
  }

  func send(code: String) {
    switch state {
    case .codeAsked(let computer), .codeWrong(let computer):
      // So that a second wrong code is seen.
      state = .codeAsked(computer)
      attempts += 1
      let attempt = attempts
      link?.send("auth_request", ["authCode": code])
      wait(Timing.replyMs) { [weak self] in
        guard let self, attempt == attempts, state == .codeAsked(computer) else { return }
        failed(computer)
      }
    default: break
    }
  }

  /// By the person: the project's clips go, nothing is tried again, and the app does not
  /// connect by itself until the person connects.
  func disconnect() {
    wasOff = nil
    memory.isOff = true
    cancel()
  }

  /// Gives up what is being tried. What the app does at its next start stays as it was.
  func cancel() {
    leave()
    finder.stop()
    drop()
    removeProject()
    state = (paired ?? state.computer).map { .disconnected($0) } ?? .idle
  }

  /// The app came to the front or the network is back.
  func wake() {
    switch state {
    case .lost(let computer):
      open(computer)
    case .refused(let computer), .unreachable(let computer):
      state = .connecting(computer)
      retries = 0
      open(computer)
    case .looking:
      finder.start()
    default:
      break
    }
  }

  /// An attempt to reach the paired computer is given up.
  private func leave() {
    if let wasOff { memory.isOff = wasOff }
    wasOff = nil
  }

  private func found(_ computer: Computer) {
    guard case .looking(var computers) = state else { return }
    if let index = computers.firstIndex(where: {
      $0.name == computer.name && $0.host == computer.host
    }) {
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
    hasNoProject = false
    // Not reported back: the desktop may never have heard of it.
    pendingPick = picks.last ?? pendingPick
    picks = []
    passedOver = nil
    fetcher.reset()
  }

  private func open(_ computer: Computer) {
    drop()
    let link = makeLink(computer)
    self.link = link
    // The state's computer, as its name can change while the link is open.
    link.onEvent = { [weak self] in self?.handle($0, from: self?.state.computer ?? computer) }
    let attempt = attempts
    wait(Timing.connectMs) { [weak self] in
      guard let self, attempt == attempts else { return }
      failed(computer)
    }
    link.open()
  }

  private func failed(_ computer: Computer) {
    drop()
    // Only a computer that has let the phone in is tried again by itself.
    if computer == paired {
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
      paired = computer
      wasOff = nil
      memory.computer = computer
      memory.isOff = false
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

  /// A computer called only by its typed address takes the name the desktop says.
  func named(_ computer: Computer, _ name: String) -> Computer {
    guard !name.isEmpty, computer.name == computer.host else { return computer }
    var known = computer
    known.name = name
    if paired == computer {
      paired = known
      memory.computer = known
    }
    return known
  }

  /// The project is here: stop asking for it, and say whether the desktop is older.
  func received(older: Bool, from computer: Computer) {
    attempts += 1
    state = older ? .older(computer) : .connected(computer)
  }

  #if DEBUG
    /// A state for a picture: nothing connects.
    func pretend(_ state: ConnectionState, paired: Computer?) {
      self.state = state
      self.paired = paired
    }
  #endif
}
