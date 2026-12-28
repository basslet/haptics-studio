/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Observation
import SwiftUI

/// What Play knows about the computer.
nonisolated struct Desk: Equatable, Sendable {
  /// What the line above the clip says.
  enum Note: Sendable { case lost, unreached, refused, code, older, noProject }
  /// The computer's name on the button, `nil` while there is nothing to show of one.
  var computer: String?
  var isLive = false
  /// The button opens the panel; else the way to a computer.
  var isPaired = false
  var note: Note?
  /// Of each clip of the project.
  var states: [String: ClipLoading] = [:]
  /// Lost a moment ago: nothing moves on the screen for that.
  var isRetrying = false
  var change: Desktop.Change?
  var isEmptyProject = false
}

/// The one `Desktop` of the app, joined to Play: hands it the project and its clips, tells the
/// desktop what was picked, and says how the connection changed. `Desktop` holds the rules.
@Observable final class Pairing {
  /// What is read from the desktop; a change of it brings Play up to date.
  private struct Listing {
    var state: ConnectionState
    var paired: Computer?
    var project: Message.ProjectData?
    var clips: [String: Clip]
    var states: [String: ClipLoading]
    var openID: String?
    var change: Desktop.Change?
    var hasNoProject: Bool
  }

  let desktop: Desktop
  let connect: ConnectModel
  @ObservationIgnored private let model: PlayModel
  @ObservationIgnored private let demos: [ClipSection]
  @ObservationIgnored private let wait: Player.Wait
  @ObservationIgnored private let announce: @MainActor (LocalizedStringResource) -> Void
  /// Counts the losses, so that the timer of an earlier one does nothing.
  @ObservationIgnored private var losses = 0
  private var isLost = false
  private var isLostForLong = false
  @ObservationIgnored private var said: Said?
  private enum Said: Equatable {
    case connected
    case note(Desk.Note)
  }

  init(
    desktop: Desktop, model: PlayModel, wait: @escaping Player.Wait = Player.sleep,
    announce: @escaping @MainActor (LocalizedStringResource) -> Void = Pairing.post
  ) {
    self.desktop = desktop
    self.model = model
    self.wait = wait
    self.announce = announce
    demos = model.sections
    connect = ConnectModel(desktop, wait: wait)
    model.desk.isPaired = desktop.paired != nil
    desktop.onClip = { [weak model] in model?.player.update($0) }
    model.onPick = { [weak desktop] in desktop?.pick($0) }
  }

  static func post(_ words: LocalizedStringResource) {
    AccessibilityNotification.Announcement(String(localized: words)).post()
  }

  /// Brings Play up to date now and after every change.
  func watch() {
    let listing = withObservationTracking {
      // A short loss becomes a lasting one by the clock.
      _ = isLostForLong
      return read()
    } onChange: { [weak self] in
      // Once all of a change is made, not in the middle of it.
      Task { @MainActor in self?.watch() }
    }
    show(listing)
  }

  func apply() { show(read()) }

  private func read() -> Listing {
    let ids = desktop.project?.clips.map(\.id) ?? []
    return Listing(
      state: desktop.state, paired: desktop.paired, project: desktop.project, clips: desktop.clips,
      states: Dictionary(uniqueKeysWithValues: ids.map { ($0, desktop.loading($0)) }),
      openID: desktop.openID, change: desktop.lastChange, hasNoProject: desktop.hasNoProject)
  }

  private func show(_ listing: Listing) {
    time(listing.state)
    var desk = Desk()
    desk.isPaired = listing.paired != nil
    switch listing.state {
    case .idle, .looking, .disconnected: break
    case .connecting(let computer), .codeAsked(let computer), .codeWrong(let computer),
      .connected(let computer), .older(let computer), .lost(let computer),
      .refused(let computer), .unreachable(let computer):
      if desk.isPaired { desk.computer = computer.name }
    }
    desk.isLive = listing.state.isConnected
    desk.note = note(listing)
    desk.isRetrying = isLost && !isLostForLong
    desk.states = listing.states
    desk.change = listing.change
    desk.isEmptyProject = listing.project?.clips.isEmpty == true
    showClips(listing)
    if model.desk != desk { model.desk = desk }
    say(listing.state, note: desk.note)
    // The way in has done its work.
    if model.panel == .pair, listing.state.isConnected {
      model.panel = nil
      model.tab = .play
    }
  }

  private func time(_ state: ConnectionState) {
    guard case .lost = state else {
      if isLost { losses += 1 }
      if isLost { isLost = false }
      if isLostForLong { isLostForLong = false }
      return
    }
    guard !isLost else { return }
    isLost = true
    losses += 1
    let loss = losses
    wait(Timing.lostNoteMs) { [weak self] in
      if let self, loss == losses { isLostForLong = true }
    }
  }

  private func note(_ listing: Listing) -> Desk.Note? {
    switch listing.state {
    case .idle, .looking, .connecting, .unreachable, .disconnected: nil
    case .connected: listing.hasNoProject ? .noProject : nil
    case .codeAsked, .codeWrong: listing.paired == nil ? nil : .code
    case .older: listing.hasNoProject ? .noProject : .older
    case .refused: listing.paired == nil ? nil : .refused
    // "Clips still play" only where one of them does.
    case .lost:
      isLostForLong
        ? (listing.clips.values.contains { $0.shape.lengthMs > 0 } ? .lost : .unreached) : nil
    }
  }

  private func showClips(_ listing: Listing) {
    guard let project = listing.project else {
      if model.project != nil { model.show(demos, open: model.openID) }
      return
    }
    let empty = Shape(lengthMs: 0, amplitude: [], frequency: [], emphasis: [])
    let names = Dictionary(uniqueKeysWithValues: project.clips.map { ($0.id, $0.name) })
    let sections = project.groups.map { group in
      ClipSection(
        title: group.name,
        clips: group.clips.compactMap { id in
          // One that is still on its way is listed, with nothing to play.
          names[id].map { listing.clips[id] ?? Clip(id: id, name: $0, shape: empty) }
        })
    }
    let open = listing.openID ?? model.openID
    guard
      sections != model.sections || project.name != model.project
        || (open != model.openID && names[open ?? ""] != nil)
    else { return }
    model.show(sections, open: open, project: project.name)
  }

  /// A change of the connection is spoken once, a short loss not at all.
  private func say(_ state: ConnectionState, note: Desk.Note?) {
    switch state {
    case .connected(let computer), .older(let computer):
      if said != .connected { announce("Connected to \(computer.name)") }
      said = .connected
    case .disconnected:
      if said != nil { announce("Disconnected") }
      said = nil
    case .idle, .looking, .connecting, .codeAsked, .codeWrong, .lost, .refused, .unreachable:
      // What the line on Play says about a connection that is gone.
      guard let note, said != .note(note) else { return }
      announce(note.words)
      said = .note(note)
    }
  }
}
