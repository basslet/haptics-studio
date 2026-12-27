/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The white button. The press starts on touch down; a system cancel is a release.
struct PlayButton: View {
  /// A button of a lesson that stands beside another.
  static let pairDiameter: CGFloat = 124
  /// `count` buttons in one row of this width.
  static func diameter(of count: Int, in width: CGFloat) -> CGFloat {
    max(0, min(pairDiameter, width / CGFloat(count) - 4))
  }
  /// The room left and right of a caption, as a part of the diameter.
  static let captionPadding = 0.12
  /// How far a caption shrinks to stay in one piece.
  static let captionScale = 0.3

  let model: PlayModel
  let voice: PlayModel.Voice
  let diameter: CGFloat
  /// What a screen reader calls it beside Play or Stop.
  var name: LocalizedStringResource?
  /// A word on the button in place of the triangle, as it is written.
  var caption: String?
  /// The clip on stage that this button plays; `nil` where the voice has one clip.
  var clipID: String?
  /// The fingers on the button, a second one too.
  @State private var fingers: Set<Int> = []
  @Environment(\.accessibilityReduceMotion) private var reduceMotion

  /// From the library, not the stage: a screen below shows its own during a swipe back.
  private var clip: RenderedClip? {
    clipID.map { id in model.library.first { $0.id == id } } ?? model.clip(of: voice)
  }
  /// Several buttons may share a voice: only the one whose clip is on shows what it does.
  private var mine: Bool { clipID == nil || clipID == model.stagedID }
  private var empty: Bool { (clip?.shape.lengthMs ?? 0) == 0 }
  private var halted: Bool { mine && model.halted == voice }
  private var playing: Bool { mine && model.playing == voice }

  var body: some View {
    let pressed = !reduceMotion && !empty && (!fingers.isEmpty || playing)
    ZStack {
      Circle().fill(empty ? Colors.chip.color : Colors.touch.color)
      if let caption, !halted {
        Text(verbatim: caption)
          .inter(20, .semibold, .title3)
          // One word shrinks instead of breaking within.
          .lineLimit(caption.contains(" ") ? 2 : 1)
          .multilineTextAlignment(.center)
          .minimumScaleFactor(Self.captionScale)
          .padding(diameter * Self.captionPadding)
          .foregroundStyle(empty ? Colors.dimText.color : Colors.ink.color)
      } else {
        Image(systemName: halted ? "stop.fill" : "play.fill")
          .resizable()
          .scaledToFit()
          .frame(width: diameter * (halted ? 0.22 : 0.2))
          .offset(x: halted ? 0 : diameter * 0.03)
          .foregroundStyle(empty ? Colors.dimText.color : Colors.ink.color)
      }
    }
    .scaleEffect(pressed ? 0.96 : 1)
    .overlay {
      PressSurface(shape: .circle) { event in
        switch event {
        case .down(let finger, _):
          fingers.insert(finger)
          choose()
          model.send(.press(finger: finger), to: voice)
        case .move: break
        case .up(let finger):
          fingers.remove(finger)
          if mine { model.send(.release(finger: finger), to: voice) }
        case .cancel(let finger):
          fingers.remove(finger)
          if mine { model.send(.cancel(finger: finger), to: voice) }
        }
      }
    }
    .frame(width: diameter, height: diameter)
    .accessibilityElement()
    .accessibilityAddTraits(.isButton)
    .accessibilityLabel(label)
    .accessibilityValue(Text(spokenLength))
    .accessibilityAction {
      choose()
      model.send(.activate, to: voice)
    }
    .accessibilityIdentifier(clipID.map { "lesson.\($0)" } ?? "play.\(voice)")
  }

  private func choose() {
    if let clipID { model.stage(clipID) }
  }

  /// Play's line says more than the length, and only of Play's clip.
  private var spokenLength: LocalizedStringResource {
    voice == .lesson
      ? Length.text(lengthMs: clip?.shape.lengthMs ?? 0, elapsedMs: nil) : model.spokenLength
  }

  private var label: Text {
    let action = playing ? Text("Stop") : Text("Play")
    if let caption { return Text("\(action), \(Text(verbatim: caption))") }
    return name.map { Text("\(action), \(Text($0))") } ?? action
  }
}
