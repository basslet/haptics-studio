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
    .sheet(item: sheet) { panel in
      switch panel {
      case .clips:
        ClipList(model: model, done: { model.panel = nil })
          .presentationDetents([.fraction(0.72), .large])
          .presentationBackground(Colors.card.color)
      case .simpler:
        SimplerPanel(model: model)
          .presentationDetents([.large])
          .presentationBackground(Colors.card.color)
      // Not sheets from below: `AppShell` shows them.
      case .connect, .pair:
        EmptyView()
      }
    }
    .onChange(of: wide) {
      // The list is beside Play now.
      if wide, model.panel == .clips { model.panel = nil }
    }
  }

  /// The panels that rise from below.
  private var sheet: Binding<PlayModel.Panel?> {
    Binding(
      get: { [.clips, .simpler].first { $0 == model.panel } },
      set: { if $0 == nil, [.clips, .simpler].contains(model.panel) { model.panel = nil } })
  }
}

/// The title of a panel and its way out.
struct PanelHeader: View {
  let title: Text
  var subtitle: String?
  let done: () -> Void

  var body: some View {
    HStack {
      VStack(alignment: .leading, spacing: 2) {
        title
          .inter(20, .semibold, .title3)
          .fixedSize(horizontal: false, vertical: true)
          .accessibilityAddTraits(.isHeader)
        if let subtitle {
          Text(verbatim: subtitle)
            .inter(14, .regular, .subheadline)
            .foregroundStyle(Colors.dimText.color)
            .fixedSize(horizontal: false, vertical: true)
        }
      }
      Spacer(minLength: 8)
      Button(action: done) {
        Text("Done")
          .inter(17, .semibold)
          // A sheet that floats is drawn a little smaller than it is laid out.
          .frame(minWidth: 64, minHeight: 52)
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

  /// The least the ring gets. The words inside the ring of Scroll need more of it where the
  /// text is large.
  private var ringHeight: CGFloat {
    model.mode == .scroll && typeSize.isAccessibilitySize ? 340 : 160
  }

  private var column: some View {
    VStack(spacing: 0) {
      topBar
      if !model.hasHaptics {
        NoteLine(
          text: "No haptics on this device, only sound.", symbol: "iphone.slash", limit: true
        )
        .padding(.horizontal, 20)
        .padding(.top, 8)
      }
      if let note = model.desk.note {
        NoteLine(text: note.words, symbol: "laptopcomputer")
          .padding(.horizontal, 20)
          .padding(.top, 8)
          .accessibilityIdentifier("note")
      }
      if model.desk.isEmptyProject {
        emptyProject
      } else {
        player
      }
    }
  }

  @ViewBuilder private var player: some View {
    ClipHeader(model: model, wide: wide)
      .padding(.top, 8)
    RingArea(model: model)
      .frame(minHeight: ringHeight, idealHeight: ringHeight, maxHeight: .infinity)
    if (model.clip?.shape.lengthMs ?? 0) >= Constants.stoppableLengthMs {
      stopHint
    }
    ModePicker(model: model)
      .padding(.horizontal, 20)
    SimplerButton(model: model)
      .padding(.vertical, 12)
  }

  private var emptyProject: some View {
    VStack(spacing: 8) {
      Text("No clips yet")
        .inter(30, .semibold, .title1)
        .foregroundStyle(Colors.touch.color)
        .accessibilityAddTraits(.isHeader)
      Text("Add a clip to this project on your computer.")
        .inter(17)
        .foregroundStyle(Colors.dimText.color)
    }
    .multilineTextAlignment(.center)
    .fixedSize(horizontal: false, vertical: true)
    .padding(24)
    .frame(maxWidth: .infinity, minHeight: 240, maxHeight: .infinity)
  }

  /// The source and the way to a computer, in two rows where one is too narrow.
  private var topBar: some View {
    ViewThatFits(in: .horizontal) {
      HStack(spacing: 8) {
        source.lineLimit(1).fixedSize()
        Spacer(minLength: 8)
        connect(whole: true)
      }
      VStack(spacing: 4) {
        source
        connect(whole: false)
      }
      .multilineTextAlignment(.center)
      .frame(maxWidth: .infinity)
    }
    .padding(.horizontal, 20)
    .padding(.top, 8)
  }

  @ViewBuilder private var source: some View {
    if !wide {
      Text(model.source)
        .inter(17, .semibold, .headline)
        .accessibilityAddTraits(.isHeader)
    }
  }

  /// The computer's name once there is one; `whole` keeps it on one line.
  private func connect(whole: Bool) -> some View {
    let computer = model.desk.computer
    return Button {
      model.openConnection()
    } label: {
      HStack(spacing: 8) {
        if !typeSize.isAccessibilitySize { Image(systemName: "laptopcomputer") }
        Group {
          if let computer { Text(verbatim: computer) } else { Text("Connect") }
        }
        .lineLimit(whole ? 1 : nil)
        .fixedSize(horizontal: whole, vertical: true)
        if computer != nil { Dot(live: model.desk.isLive) }
      }
      .inter(14, .semibold, .subheadline)
      .padding(.horizontal, 16)
      .frame(minHeight: 48)
      .background(Colors.chip.color, in: Capsule())
    }
    .accessibilityValue(
      computer == nil
        ? Text(verbatim: "")
        : Text(model.desk.isLive ? "Connected" : "Not connected")
    )
    .accessibilityIdentifier("connect")
  }

  /// There while a long one-shot plays. For such a clip its room is held in every mode, so that
  /// the play button stays in place.
  @ViewBuilder private var stopHint: some View {
    let line = Text("Press and hold to stop, tap to restart")
      .inter(15, .regular, .subheadline)
      .foregroundStyle(Colors.dimText.color)
      .multilineTextAlignment(.center)
      .fixedSize(horizontal: false, vertical: true)
      .padding(.horizontal, 20)
      .padding(.bottom, 8)
    // Not there for a screen reader either while it is not to be seen.
    if model.mode == .oneshot, model.playing == .play || model.halted == .play {
      line
    } else {
      line.hidden()
    }
  }
}
