/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// The clips of the first screen, of a lesson step and of the test tap: they play through the
/// same player and the same rules as Play's, in One-shot and as designed.
extension PlayModel {
  /// The demo the first screen plays.
  static let startClip = "rowing"

  var stagedClip: RenderedClip? { stage.first { $0.id == stagedID } }

  func clip(of voice: Voice) -> RenderedClip? { voice == .lesson ? stagedClip : clip }

  /// What the screen that shows plays; none where Play's clip is on.
  private var stageIDs: [String] {
    if isAtStart { return [Self.startClip] }
    switch tab {
    case .play: return []
    case .learn:
      guard case .step(let lesson, let index) = learnPath.last else { return [] }
      return lesson.steps[index].clips
    case .settings: return settingsPath.last == .phone ? [ThisPhoneScreen.tap] : []
    }
  }

  /// Puts that on, ready ahead of a press.
  func restage() {
    let clips = stageIDs.compactMap { id in library.first { $0.id == id } }
    guard clips != stage else { return }
    leave()
    stage = clips
    stagedID = clips.first?.id
    ready()
  }

  /// The button of this clip is about to be pressed: another one stops.
  func stage(_ id: String) {
    guard id != stagedID, stage.contains(where: { $0.id == id }) else { return }
    leave()
    stagedID = id
    ready()
  }

  /// A second tap while the next screen slides in adds nothing: `screen` is the one tapped.
  func push(_ route: LearnRoute, on screen: LearnRoute?) {
    if learnPath.last == screen { learnPath.append(route) }
  }

  func push(_ route: SettingsRoute, on screen: SettingsRoute?) {
    if settingsPath.last == screen { settingsPath.append(route) }
  }
}
