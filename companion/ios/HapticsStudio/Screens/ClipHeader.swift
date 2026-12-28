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
  /// How far the name follows a swipe; it goes back by itself, also after a system cancel.
  @GestureState private var drag: CGFloat = 0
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
    Group {
      if wide {
        title
          .accessibilityElement(children: .combine)
          .accessibilityAddTraits(.isHeader)
      } else {
        Button {
          model.panel = .clips
        } label: {
          title
        }
        .buttonStyle(.plain)
        .accessibilityHint(Text("Choose a clip"))
      }
    }
    .offset(x: reduceMotion ? 0 : drag)
    .highPriorityGesture(swipe)
    .accessibilityIdentifier("clipName")
  }

  private var title: some View {
    HStack(spacing: 6) {
      Text(model.clip?.name ?? "")
        .inter(30, .semibold, .title1)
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

  private var swipe: some Gesture {
    DragGesture(minimumDistance: 10)
      .updating($drag) { value, drag, _ in drag = max(-90, min(90, value.translation.width)) }
      .onEnded {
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

/// Redraws by itself while the clip plays, to count the seconds, and as the last change grows
/// older. Nothing else does.
private struct LengthLine: View {
  let model: PlayModel

  private var period: Double {
    if model.playing == .play { return 0.1 }
    return model.changeAge(of: model.openID, at: Date()) == nil ? 3600 : 1
  }

  var body: some View {
    TimelineView(.periodic(from: .now, by: period)) { context in
      Text(model.lengthLine(at: context.date))
        .inter(15, .regular, .subheadline, tabular: true)
        .foregroundStyle(Colors.dimText.color)
        .multilineTextAlignment(.center)
        .fixedSize(horizontal: false, vertical: true)
        .accessibilityLabel(Text(model.spokenLine(at: context.date)))
        .accessibilityIdentifier("length")
    }
  }
}
