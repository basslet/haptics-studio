/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The clip's name between the arrows, and its length. A swipe on the name changes the clip,
/// a tap opens the list.
struct ClipHeader: View {
  let model: PlayModel
  /// The list stands beside, so the name opens nothing and needs no arrows.
  let wide: Bool
  @State private var drag: CGFloat = 0
  @Environment(\.accessibilityReduceMotion) private var reduceMotion

  var body: some View {
    HStack(spacing: 0) {
      if !wide { arrow("chevron.left", "Previous clip", -1) }
      VStack(spacing: 2) {
        name
        LengthLine(model: model)
      }
      .frame(maxWidth: .infinity)
      if !wide { arrow("chevron.right", "Next clip", 1) }
    }
    .padding(.horizontal, 8)
  }

  private var name: some View {
    Button {
      if !wide { model.panel = .clips }
    } label: {
      HStack(spacing: 6) {
        Text(model.clip?.name ?? "")
          .font(Inter.font(30, .semibold, .title))
          .foregroundStyle(Colors.touch.color)
          .multilineTextAlignment(.center)
          .fixedSize(horizontal: false, vertical: true)
        if !wide {
          Image(systemName: "chevron.down")
            .font(.footnote.weight(.semibold))
            .foregroundStyle(Colors.dimText.color)
        }
      }
      .frame(maxWidth: .infinity, minHeight: 48)
      .contentShape(Rectangle())
    }
    .buttonStyle(.plain)
    .offset(x: reduceMotion ? 0 : drag)
    .highPriorityGesture(swipe)
    .accessibilityIdentifier("clipName")
    .accessibilityHint(wide ? Text("") : Text("Choose a clip"))
  }

  private var swipe: some Gesture {
    DragGesture(minimumDistance: 10)
      .onChanged { drag = max(-90, min(90, $0.translation.width)) }
      .onEnded {
        drag = 0
        let width = $0.translation.width
        if abs(width) >= Constants.swipeDistance { model.step(width < 0 ? 1 : -1) }
      }
  }

  private func arrow(_ symbol: String, _ label: LocalizedStringKey, _ by: Int) -> some View {
    Button {
      model.step(by)
    } label: {
      Image(systemName: symbol)
        .font(.title3.weight(.medium))
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
        .foregroundStyle(Colors.dimText.color)
        .frame(width: 48, height: 56)
        .contentShape(Rectangle())
    }
    .accessibilityLabel(Text(label))
  }
}

/// Redraws by itself while the clip plays, to count the seconds.
private struct LengthLine: View {
  let model: PlayModel

  var body: some View {
    TimelineView(.periodic(from: .now, by: model.playing == .play ? 0.1 : 3600)) { _ in
      Text(model.lengthLine)
        .font(Inter.font(15, .regular, .subheadline))
        .foregroundStyle(Colors.dimText.color)
        .multilineTextAlignment(.center)
        .fixedSize(horizontal: false, vertical: true)
        .accessibilityIdentifier("length")
    }
  }
}
