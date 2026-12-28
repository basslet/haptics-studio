/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// Settings: this phone, the paired computer, help and what the app is made of. One column,
/// also unfolded.
struct SettingsScreen: View {
  @Bindable var model: PlayModel
  let desktop: Desktop
  let showStart: () -> Void
  @Environment(\.openURL) private var openURL
  @Environment(\.dynamicTypeSize) private var typeSize

  var body: some View {
    NavigationStack(path: $model.settingsPath) {
      rows
        .toolbar(.hidden, for: .navigationBar)
        .backSwipe()
        .navigationDestination(for: SettingsRoute.self) { route in
          switch route {
          case .phone: ThisPhoneScreen(model: model)
          case .licences: LicencesScreen(model: model)
          case .licence(let licence): LicenceScreen(licence: licence)
          }
        }
    }
  }

  private var rows: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: 18) {
        PageTitle(text: "Settings")
          .padding(.horizontal, 8)
        thisPhone
        RowGroup(title: "Computer") { computer }
        RowGroup(title: "Help") {
          LinkRow(title: Text("Show the first screen again"), action: showStart)
          Divider()
          LinkRow(title: Text("Report a problem"), symbol: "arrow.up.right") {
            openURL(Links.report)
          }
        }
        RowGroup(title: "About") {
          LinkRow(title: Text("Licences")) { model.push(.licences, on: nil) }
          Divider()
          LinkRow(title: Text("Source code"), symbol: "arrow.up.right") { openURL(Links.source) }
          Divider()
          InfoRow(name: "Version", value: Self.version)
        }
      }
      .padding(.horizontal, 16)
      .padding(.vertical, 24)
      .column()
    }
    .background(Colors.background.color)
    .foregroundStyle(Colors.text.color)
  }

  /// As the build says it.
  static var version: String {
    Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
  }

  private var thisPhone: some View {
    Button {
      model.push(.phone, on: nil)
    } label: {
      HStack(spacing: 14) {
        if !typeSize.isAccessibilitySize,
          let clip = model.library.first(where: { $0.id == "rowing" })
        {
          MiniRing(shape: clip.shape, side: 68)
        }
        VStack(alignment: .leading, spacing: 2) {
          Text("This phone").inter(19, .semibold, .headline)
          Text("\(PhoneReport.modelName): what its haptics can do")
            .inter(15, .regular, .subheadline)
            .foregroundStyle(Colors.dimText.color)
        }
        .multilineTextAlignment(.leading)
        .fixedSize(horizontal: false, vertical: true)
        Spacer(minLength: 8)
        Chevron()
      }
      .padding(16)
      .frame(minHeight: 96)
      .background(Colors.card.color, in: RoundedRectangle(cornerRadius: 16))
      .contentShape(Rectangle())
    }
    .buttonStyle(.plain)
    .accessibilityIdentifier("thisPhone")
  }

  private var computer: some View {
    Button {
      model.openConnection()
    } label: {
      HStack(spacing: 12) {
        VStack(alignment: .leading, spacing: 2) {
          if let paired = desktop.paired {
            Text(verbatim: paired.name).inter(17, .semibold, .headline)
            Text(desktop.words)
              .inter(15, .regular, .subheadline)
              .foregroundStyle(Colors.dimText.color)
          } else {
            Text("Connect to a computer").inter(17, .semibold, .headline)
          }
        }
        .multilineTextAlignment(.leading)
        .fixedSize(horizontal: false, vertical: true)
        Spacer(minLength: 8)
        Chevron()
      }
      .padding(16)
      .frame(minHeight: 56)
      .contentShape(Rectangle())
    }
    .buttonStyle(.plain)
    .accessibilityIdentifier("computer")
  }
}

/// Rows that belong together, under their heading.
struct RowGroup<Rows: View>: View {
  let title: LocalizedStringKey
  @ViewBuilder var rows: Rows

  var body: some View {
    VStack(alignment: .leading, spacing: 8) {
      Text(title)
        .inter(14, .semibold, .subheadline)
        .foregroundStyle(Colors.dimText.color)
        .accessibilityAddTraits(.isHeader)
        .padding(.horizontal, 16)
      VStack(spacing: 0) { rows }
        .background(Colors.card.color, in: RoundedRectangle(cornerRadius: 16))
    }
  }
}

/// A row that leads somewhere: a chevron stays in the app, an arrow leaves it.
struct LinkRow: View {
  let title: Text
  var symbol = "chevron.right"
  let action: () -> Void

  var body: some View {
    Button(action: action) {
      HStack(spacing: 12) {
        title
          .inter(17)
          .multilineTextAlignment(.leading)
          .fixedSize(horizontal: false, vertical: true)
        Spacer(minLength: 8)
        Chevron(symbol: symbol)
      }
      .padding(.horizontal, 16)
      .padding(.vertical, 8)
      .frame(minHeight: 48)
      .contentShape(Rectangle())
    }
    .buttonStyle(.plain)
  }
}

private struct Chevron: View {
  var symbol = "chevron.right"

  var body: some View {
    Image(systemName: symbol)
      .foregroundStyle(Colors.dimText.color)
      .accessibilityHidden(true)
  }
}
