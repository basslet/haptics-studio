/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Observation

/// A group of the clip list; the demos are one without a title.
nonisolated struct ClipSection: Equatable, Sendable {
  var title: String?
  var clips: [Clip]
}

/// What the screens show and do. The rules are in the units and in `Player`; this passes on
/// what was touched and says who leaves Play. `PlayModel+Events.swift` holds the playing.
@Observable final class PlayModel {
  enum Tab { case play, learn, settings }
  enum Panel: String, Identifiable {
    case clips, simpler, connect, pair
    var id: String { rawValue }
  }
  /// Which button plays: the ring on Play, one of the two in the simpler phone's panel, or one
  /// of a lesson or of This phone.
  enum Voice: CaseIterable { case play, designed, simpler, lesson }

  /// The ring of a play that started, also for a moment after it ended.
  struct Lit: Equatable {
    var voice: Voice
    /// As it started: an edit does not change a play that runs.
    var clip: Clip
    var startedAt: Double
  }

  let player: Player
  let phones: SimplerPhones
  var mode = PlayMode.oneshot {
    didSet {
      guard mode != oldValue else { return }
      leave()
      gapMs = nil
    }
  }
  var tab = Tab.play {
    didSet {
      guard tab != oldValue else { return }
      leave()
      restage()
    }
  }
  /// Where Learn and Settings are. Leaving a screen there stops its clip.
  var learnPath: [LearnRoute] = [] {
    didSet {
      guard learnPath != oldValue else { return }
      leave()
      restage()
    }
  }
  var settingsPath: [SettingsRoute] = [] {
    didSet {
      guard settingsPath != oldValue else { return }
      leave()
      restage()
    }
  }
  /// The first start's clip to feel shows in place of the tabs.
  var isAtStart = false {
    didSet {
      guard isAtStart != oldValue else { return }
      leave()
      restage()
    }
  }
  /// The demos and the lesson clips, for Learn and This phone.
  @ObservationIgnored var library: [Clip] = []
  /// The clips of the screen that shows, in place of Play's; `stagedID` is the one that plays.
  var stage: [Clip] = []
  var stagedID: String?
  var desk = Desk()
  var panel: Panel? {
    didSet { if panel != oldValue { leave() } }
  }
  var sections: [ClipSection]
  /// The open project's name; `nil` while the clips are the demos.
  var project: String?
  var openID: String?
  var playing: Voice?
  /// The button that a finger silenced and has not let go.
  var halted: Voice?
  var lit: Lit?
  var gripDeg = 90.0
  var turned = false
  var gapMs: Int?
  /// The elapsed time the ring shows instead of the clock's, for pictures.
  var frozenMs: Double?
  /// Shown where the device has no haptics, and where the volume is at zero.
  var hasHaptics: Bool
  var forcedVolumeZero: Bool?

  #if DEBUG
    /// Drawings of its rings so far, for the test that the counting seconds redraw none.
    @ObservationIgnored var ringsDrawn = 0
  #endif
  /// A clip was picked by the person.
  @ObservationIgnored var onPick: ((String) -> Void)?
  @ObservationIgnored let now: () -> Double
  @ObservationIgnored let wait: Player.Wait
  @ObservationIgnored var logics: [Voice: PlayLogic] = [:]
  @ObservationIgnored var lastHitAt: Double?
  /// Counts the starts, so that the end of an earlier one does not darken the ring.
  @ObservationIgnored var starts = 0

  /// What the clips are, above Play and the list.
  var source: String { project ?? String(localized: "Demos") }
  var clips: [Clip] { sections.flatMap(\.clips) }
  var clip: Clip? { clips.first { $0.id == openID } }

  init(
    player: Player, phones: SimplerPhones, sections: [ClipSection],
    now: @escaping () -> Double = { ProcessInfo.processInfo.systemUptime * 1000 },
    wait: @escaping Player.Wait = Player.sleep
  ) {
    self.player = player
    self.phones = phones
    self.sections = sections
    self.now = now
    self.wait = wait
    hasHaptics = player.hasHaptics
    openID = sections.first?.clips.first?.id
    player.simpler = phones.active
    player.onEnded = { [weak self] in self?.ended() }
    player.onCut = { [weak self] in self?.leave() }
    ready()
  }

  /// Other clips, or the same ones after an edit.
  func show(_ sections: [ClipSection], open: String?, project: String? = nil) {
    self.project = project
    let clips = sections.flatMap(\.clips)
    let id = clips.contains { $0.id == open } ? open : clips.first?.id
    // Before the list changes: stopping needs the clip that plays.
    if id != openID { leave(keepingStage: true) }
    self.sections = sections
    if id != openID { select(id) } else { ready() }
  }

  func open(_ id: String) {
    guard clips.contains(where: { $0.id == id }) else { return }
    if id != openID {
      leave()
      select(id)
    }
    // Also for the clip that is shown: the desktop may have none open.
    onPick?(id)
  }

  /// The next clip, or the previous one; the list wraps around.
  func step(_ by: Int) {
    let ids = clips.map(\.id)
    guard let index = ids.firstIndex(where: { $0 == openID }) else { return }
    open(ids[((index + by) % ids.count + ids.count) % ids.count])
  }

  private func select(_ id: String?) {
    openID = id
    logics = logics.filter { $0.key == .lesson }
    gapMs = nil
    ready()
  }

  /// Hands the open clip and its neighbours, or the stage, to the player, ahead of a press.
  func ready() {
    if let stagedClip {
      player.open(stagedClip, neighbours: stage)
      return
    }
    let clips = clips
    guard let index = clips.firstIndex(where: { $0.id == openID }) else { return }
    let near = [(index + 1) % clips.count, (index + clips.count - 1) % clips.count]
    player.open(clips[index], neighbours: near.map { clips[$0] })
  }

  func pick(_ phone: Simpler.Phone?) {
    leave()
    phones.selected = phone
    apply()
  }

  /// Keeps the settings; `apply` hands them to the player once the person lets go.
  func change(_ settings: Settings, applying: Bool = true) {
    phones.set(settings)
    if applying { apply() }
  }

  func reset() {
    phones.reset()
    apply()
  }

  /// Ahead of the press: the player prepares its clips again.
  func apply() {
    if player.simpler != phones.active { player.simpler = phones.active }
  }

  /// The clip as it is drawn for a button: as it plays.
  func shape(of clip: Clip, _ voice: Voice) -> Shape {
    guard voice != .designed, voice != .lesson, let settings = phones.active else {
      return clip.shape
    }
    return Simpler.apply(settings, to: clip.shape)
  }

  /// The clip of a button's ring: the one that started while it is lit, else the open one.
  func shown(_ voice: Voice) -> Clip? {
    if let lit, lit.voice == voice { lit.clip } else { clip(of: voice) }
  }

  func ring(_ voice: Voice, of clip: Clip?) -> Ring {
    let empty = Shape(lengthMs: 0, amplitude: [], frequency: [], emphasis: [])
    return Ring(shape: clip.map { shape(of: $0, voice) } ?? empty, mode: mode(of: voice))
  }

  /// The panel's buttons have no ring to drag: in Scroll they play once. A lesson always does.
  func mode(of voice: Voice) -> PlayMode {
    if voice == .lesson { return .oneshot }
    return voice != .play && mode == .scroll ? .oneshot : mode
  }
}
