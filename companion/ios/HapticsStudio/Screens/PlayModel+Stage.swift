/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// The clips of a lesson step and of the test tap: they play through the same player and the
/// same rules as Play's, in One-shot and as designed.
extension PlayModel {
  var stagedClip: RenderedClip? { stage.first { $0.id == stagedID } }

  func clip(of voice: Voice) -> RenderedClip? { voice == .lesson ? stagedClip : clip }

  /// Makes the clips of a screen ready ahead of a press.
  func put(onStage ids: [String]) {
    let clips = ids.compactMap { id in library.first { $0.id == id } }
    guard clips != stage else { return }
    leave()
    stage = clips
    stagedID = clips.first?.id
    ready()
  }

  /// The button of this clip is about to be pressed: another one stops.
  func stage(_ id: String) {
    if !stage.contains(where: { $0.id == id }) { put(onStage: [id]) }
    guard id != stagedID else { return }
    leave()
    stagedID = id
    ready()
  }

  /// Back to Play's clip.
  func clearStage() {
    guard !stage.isEmpty else { return }
    leave()
    stage = []
    stagedID = nil
    ready()
  }
}
