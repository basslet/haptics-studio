/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// Play: the clip's name, its ring, the modes and the way to the simpler phone. On an unfolded
/// phone the clip list stands beside it.
struct PlayScreen: View {
  @Bindable var model: PlayModel
  let wide: Bool

  var body: some View {
    HStack(spacing: 0) {
      if wide {
        ClipList(model: model, done: nil)
          .frame(maxWidth: .infinity)
          .background(Colors.card.color)
      }
      PlayColumn(model: model, wide: wide)
        .frame(maxWidth: .infinity)
    }
    .background(Colors.background.color)
    .foregroundStyle(Colors.text.color)
    .sheet(item: $model.panel) { panel in
      switch panel {
      case .clips:
        ClipList(model: model, done: { model.panel = nil })
          .presentationDetents([.fraction(0.72), .large])
          .presentationBackground(Colors.card.color)
      case .simpler:
        SimplerPanel(model: model)
          .presentationDetents([.large])
          .presentationBackground(Colors.card.color)
      case .connect:
        PanelHeader(title: "Connect") { model.panel = nil }
          .padding(12)
          .frame(maxHeight: .infinity, alignment: .top)
          .presentationBackground(Colors.card.color)
      }
    }
    .onChange(of: wide) {
      // The list is beside Play now.
      if wide, model.panel == .clips { model.panel = nil }
    }
  }
}

/// The title of a panel and its way out.
struct PanelHeader: View {
  let title: LocalizedStringKey
  let done: () -> Void

  var body: some View {
    HStack {
      Text(title)
        .font(Inter.font(20, .semibold, .title3))
        .accessibilityAddTraits(.isHeader)
      Spacer(minLength: 8)
      Button(action: done) {
        Text("Done")
          .font(Inter.font(17, .semibold))
          .frame(minWidth: 64, minHeight: 48)
      }
    }
    .padding(.leading, 16)
    .foregroundStyle(Colors.text.color)
  }
}

private struct PlayColumn: View {
  let model: PlayModel
  let wide: Bool
  @Environment(\.dynamicTypeSize) private var typeSize

  var body: some View {
    // The ring gives way first; only where the text alone does not fit does Play scroll.
    ViewThatFits(in: .vertical) {
      column
      ScrollView { column }
    }
  }

  private var column: some View {
    VStack(spacing: 0) {
      topBar
      if !model.hasHaptics {
        Note(text: "No haptics on this device, only sound.", symbol: "iphone.slash")
      }
      ClipHeader(model: model, wide: wide)
        .padding(.top, 8)
      RingArea(model: model)
        .frame(minHeight: 160, idealHeight: 160, maxHeight: .infinity)
      if model.mode == .oneshot,
        (model.clip?.shape.lengthMs ?? 0) >= Constants.stoppableLengthMs
      {
        stopHint
      }
      ModePicker(model: model)
        .padding(.horizontal, 20)
      SimplerButton(model: model)
        .padding(.vertical, 12)
    }
  }

  private var topBar: some View {
    HStack(spacing: 8) {
      if !wide {
        Text("Demos")
          .font(Inter.font(17, .semibold, .headline))
          .accessibilityAddTraits(.isHeader)
      }
      Spacer(minLength: 8)
      Button {
        model.panel = .connect
      } label: {
        HStack(spacing: 8) {
          if !typeSize.isAccessibilitySize { Image(systemName: "laptopcomputer") }
          Text("Connect")
        }
        .font(Inter.font(14, .semibold, .subheadline))
        .padding(.horizontal, 16)
        .frame(minHeight: 48)
        .background(Colors.chip.color, in: Capsule())
      }
      .accessibilityIdentifier("connect")
    }
    .padding(.horizontal, 20)
    .padding(.top, 8)
  }

  /// There while a long one-shot plays, and its room is held so that nothing jumps.
  private var stopHint: some View {
    let shown = model.playing == .play || model.halted == .play
    return Text("Press and hold to stop, tap to restart")
      .font(Inter.font(15, .regular, .subheadline))
      .foregroundStyle(Colors.dimText.color)
      .multilineTextAlignment(.center)
      .fixedSize(horizontal: false, vertical: true)
      .padding(.horizontal, 20)
      .padding(.bottom, 8)
      .opacity(shown ? 1 : 0)
      .accessibilityHidden(!shown)
  }
}

/// A line that says what is missing on this device.
private struct Note: View {
  let text: LocalizedStringKey
  let symbol: String

  var body: some View {
    HStack(spacing: 12) {
      Image(systemName: symbol)
        .foregroundStyle(Colors.limit.color)
        .accessibilityHidden(true)
      Text(text)
        .font(Inter.font(15, .regular, .subheadline))
        .fixedSize(horizontal: false, vertical: true)
    }
    .padding(.horizontal, 16)
    .padding(.vertical, 12)
    .frame(maxWidth: .infinity)
    .background(Colors.chip.color, in: RoundedRectangle(cornerRadius: 14))
    .overlay(RoundedRectangle(cornerRadius: 14).stroke(Colors.limit.color))
    .padding(.horizontal, 20)
    .padding(.top, 8)
  }
}
