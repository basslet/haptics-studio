/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The paired computer: connected or not, the last change, the project, the address and the way
/// out of it. It opens downwards from the top, where the computer's name is.
struct ConnectionPanel: View {
  let model: PlayModel
  let desktop: Desktop
  /// How long it takes to open or close, in seconds.
  var movingS = 0.28
  @Environment(\.accessibilityReduceMotion) private var reduceMotion

  var body: some View {
    ZStack(alignment: .top) {
      if model.panel == .connect {
        Button(action: close) {
          Color.black.opacity(0.66).ignoresSafeArea()
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text("Close"))
        .transition(.opacity)
        sheet
          .transition(reduceMotion ? .opacity : .move(edge: .top))
      }
    }
    .animation(.easeOut(duration: movingS), value: model.panel == .connect)
  }

  private func close() { model.panel = nil }

  private var computer: Computer? { desktop.state.computer ?? desktop.paired }

  private var sheet: some View {
    ViewThatFits(in: .vertical) {
      // Only where nothing scrolls: there the swipe would close the panel in its place.
      content
        .contentShape(Rectangle())
        .simultaneousGesture(
          DragGesture(minimumDistance: 30).onEnded { if $0.translation.height < -60 { close() } })
      ScrollView { content }
    }
    .frame(maxWidth: 560)
    .foregroundStyle(Colors.text.color)
    .background(
      UnevenRoundedRectangle(bottomLeadingRadius: 24, bottomTrailingRadius: 24)
        .fill(Colors.card.color)
        .ignoresSafeArea(edges: .top)
    )
    .accessibilityElement(children: .contain)
    .accessibilityAddTraits(.isModal)
    .accessibilityAction(.escape, close)
  }

  private var content: some View {
    VStack(spacing: 16) {
      PanelHeader(title: Text(verbatim: computer?.name ?? ""), done: close)
      status
      if let change = desktop.lastChange { LastChange(change: change, desktop: desktop) }
      rows
      actions
      Capsule()
        .fill(Color(white: 0.365))
        .frame(width: 40, height: 5)
        .accessibilityHidden(true)
    }
    .padding(.horizontal, 16)
    .padding(.top, 8)
    .padding(.bottom, 12)
  }

  private var status: some View {
    HStack(spacing: 10) {
      Dot(live: desktop.state.isConnected)
      Text(desktop.words)
        .inter(17)
        .fixedSize(horizontal: false, vertical: true)
      Spacer(minLength: 0)
    }
    .accessibilityElement(children: .combine)
    .accessibilityIdentifier("status")
  }

  private var rows: some View {
    VStack(spacing: 0) {
      if let project = desktop.project {
        let clips = String(localized: "\(project.clips.count) clips")
        InfoRow(name: "Project", value: String(localized: "\(project.name), \(clips)"))
        Divider()
      }
      if let computer {
        InfoRow(
          name: "Address",
          value: computer.port == Address.desktopPort
            ? computer.host : "\(computer.host):\(computer.port)")
      }
    }
    .background(Colors.chip.color, in: RoundedRectangle(cornerRadius: 14))
  }

  /// Disconnect is there in every state in which the app would try by itself.
  @ViewBuilder private var actions: some View {
    VStack(spacing: 10) {
      switch desktop.state {
      case .connected, .older, .connecting:
        disconnect
        note
      case .lost:
        disconnect
        if desktop.project == nil { another }
        note
      case .idle, .looking, .disconnected:
        again(title: "Connect")
        another
      case .unreachable:
        again(title: "Try again")
        another
        disconnect
      case .codeAsked, .codeWrong:
        BigButton(title: "Enter the code") { model.panel = .pair }
        disconnect
      case .refused:
        BigButton(title: "Open settings") {
          if let url = URL(string: UIApplication.openSettingsURLString) {
            UIApplication.shared.open(url)
          }
        }
        disconnect
      }
    }
  }

  private var disconnect: some View {
    BigButton(title: "Disconnect", primary: false) { desktop.disconnect() }
  }

  private var note: some View {
    Text("You can connect again without a code.")
      .inter(15, .regular, .subheadline)
      .foregroundStyle(Colors.dimText.color)
      .multilineTextAlignment(.center)
      .fixedSize(horizontal: false, vertical: true)
  }

  @ViewBuilder private func again(title: LocalizedStringKey) -> some View {
    if let computer {
      BigButton(title: title) { desktop.connect(to: computer) }
    }
  }

  private var another: some View {
    BigButton(title: "Connect to another computer", primary: false) { model.panel = .pair }
  }
}

/// Filled while connected, a circle while not.
struct Dot: View {
  let live: Bool

  var body: some View {
    Circle()
      .strokeBorder(live ? Colors.touch.color : Colors.dimText.color, lineWidth: live ? 6 : 2)
      .frame(width: 12, height: 12)
      .accessibilityHidden(true)
  }
}

private struct InfoRow: View {
  let name: LocalizedStringKey
  let value: String

  var body: some View {
    ViewThatFits(in: .horizontal) {
      HStack(spacing: 12) {
        label
        Spacer(minLength: 0)
        shown.lineLimit(1).fixedSize()
      }
      VStack(alignment: .leading) {
        label
        shown.fixedSize(horizontal: false, vertical: true)
      }
      .frame(maxWidth: .infinity, alignment: .leading)
    }
    .padding(.horizontal, 16)
    .padding(.vertical, 8)
    .frame(minHeight: 48)
    .accessibilityElement(children: .combine)
  }

  private var label: some View {
    Text(name)
      .inter(16)
      .fixedSize(horizontal: false, vertical: true)
  }

  private var shown: some View {
    Text(verbatim: value)
      .inter(16, tabular: true)
      .foregroundStyle(Colors.dimText.color)
  }
}

private struct LastChange: View {
  let change: Desktop.Change
  let desktop: Desktop
  @Environment(\.dynamicTypeSize) private var typeSize

  var body: some View {
    HStack(spacing: 14) {
      VStack(alignment: .leading, spacing: 2) {
        Text("Last change from the computer")
          .inter(15, .regular, .subheadline)
          .foregroundStyle(Colors.dimText.color)
        // It alone redraws as the seconds pass.
        TimelineView(.periodic(from: change.at, by: 1)) { context in
          let seconds = max(0, Int(context.date.timeIntervalSince(change.at)))
          Text(Age.text(seconds: seconds))
            .inter(30, .semibold, .title1, tabular: true)
            .foregroundStyle(Colors.touch.color)
            .accessibilityLabel(Text(Age.spoken(seconds: seconds)))
        }
        Text(verbatim: String(localized: "in “\(change.name)”"))
          .inter(15, .regular, .subheadline)
          .foregroundStyle(Colors.dimText.color)
      }
      .fixedSize(horizontal: false, vertical: true)
      Spacer(minLength: 0)
      if !typeSize.isAccessibilitySize, let clip = desktop.clips[change.clipID] {
        MiniRing(shape: clip.shape, side: 68)
      }
    }
    .padding(.horizontal, 16)
    .padding(.vertical, 18)
    .background(Colors.chip.color, in: RoundedRectangle(cornerRadius: 16))
    .accessibilityElement(children: .combine)
  }
}
