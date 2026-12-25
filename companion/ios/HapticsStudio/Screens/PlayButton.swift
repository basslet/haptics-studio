/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The white button. The press starts on touch down; a system cancel is a release.
struct PlayButton: View {
  let model: PlayModel
  let voice: PlayModel.Voice
  let diameter: CGFloat
  /// What a screen reader calls it beside Play or Stop.
  var name: LocalizedStringResource?
  @State private var down = false
  @Environment(\.accessibilityReduceMotion) private var reduceMotion

  private var empty: Bool { (model.clip?.shape.lengthMs ?? 0) == 0 }
  private var halted: Bool { model.halted == voice }
  private var playing: Bool { model.playing == voice }

  var body: some View {
    let pressed = !reduceMotion && !empty && (down || playing)
    ZStack {
      Circle().fill(empty ? Colors.chip.color : Colors.touch.color)
      Image(systemName: halted ? "stop.fill" : "play.fill")
        .resizable()
        .scaledToFit()
        .frame(width: diameter * (halted ? 0.22 : 0.28))
        .offset(x: halted ? 0 : diameter * 0.03)
        .foregroundStyle(empty ? Colors.dimText.color : Colors.ink.color)
    }
    .scaleEffect(pressed ? 0.96 : 1)
    .overlay {
      PressSurface(shape: .circle) { event in
        switch event {
        case .down(let finger, _):
          down = true
          model.send(.press(finger: finger), to: voice)
        case .move: break
        case .up(let finger):
          down = false
          model.send(.release(finger: finger), to: voice)
        case .cancel(let finger):
          down = false
          model.send(.cancel(finger: finger), to: voice)
        }
      }
    }
    .frame(width: diameter, height: diameter)
    .accessibilityElement()
    .accessibilityAddTraits(.isButton)
    .accessibilityLabel(label)
    .accessibilityValue(Text(model.lengthLine))
    .accessibilityAction { model.send(.activate, to: voice) }
    .accessibilityIdentifier("play.\(voice)")
  }

  private var label: Text {
    let action = playing ? Text("Stop") : Text("Play")
    return name.map { Text("\(action), \(Text($0))") } ?? action
  }
}
