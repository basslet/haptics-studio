/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The way to a computer: explained, found or typed, and paired with its code.
struct ConnectScreens: View {
  @Bindable var connect: ConnectModel
  /// Leaves the way in.
  let close: () -> Void
  @Environment(\.openURL) private var openURL
  @Environment(\.dynamicTypeSize) private var typeSize

  var body: some View {
    Group {
      switch connect.step {
      case .intro: intro
      case .searching: find([])
      case .found(let computers): find(computers)
      case .none: nothingFound
      case .address: AddressScreen(connect: connect)
      case .code(let computer, let wrong):
        CodeScreen(connect: connect, computer: computer, wrong: wrong)
      case .connecting(let computer): connecting(computer)
      case .refused: refused
      case .unreachable(let computer): unreachable(computer)
      case .lost(let computer): lost(computer)
      // On the way out.
      case .done: Colors.background.color
      }
    }
    .accessibilityAction(.escape, close)
  }

  private var intro: some View {
    Page {
      Illustration()
        .padding(.top, 24)
      PageTitle(text: "Find your computer")
      StepRow(number: 1, text: "Open Haptics Studio on the computer.")
      StepRow(number: 2, text: "Put the phone and the computer on the same Wi-Fi.")
      Paragraph(
        text: Text(
          """
          Your phone now asks whether this app may find devices on your network. \
          The app uses it only to reach your computer.
          """))
    } buttons: {
      BigButton(title: "Continue") { connect.proceed() }
    }
  }

  private func find(_ computers: [Computer]) -> some View {
    Page {
      TopButton(title: "Close", action: close)
      PageTitle(text: "Your computer")
      if !computers.isEmpty {
        VStack(spacing: 2) {
          ForEach(computers, id: \.self) { row($0) }
        }
        .background(Colors.card.color, in: RoundedRectangle(cornerRadius: 14))
      }
      Paragraph(
        text: computers.isEmpty ? Text("Looking for computers") : Text("Still looking for others."))
    } buttons: {
      typeInstead
    }
  }

  private func row(_ computer: Computer) -> some View {
    Button {
      connect.connect(to: computer)
    } label: {
      HStack(spacing: 14) {
        // Where the text is large, the name needs the width.
        if !typeSize.isAccessibilitySize {
          Image(systemName: "laptopcomputer").accessibilityHidden(true)
        }
        VStack(alignment: .leading, spacing: 2) {
          Text(verbatim: computer.name).inter(17, .semibold, .headline)
          Text(verbatim: computer.host)
            .inter(15, .regular, .subheadline, tabular: true)
            .foregroundStyle(Colors.dimText.color)
        }
        Spacer(minLength: 8)
        if !typeSize.isAccessibilitySize {
          Image(systemName: "chevron.right")
            .foregroundStyle(Colors.dimText.color)
            .accessibilityHidden(true)
        }
      }
      .padding(.horizontal, 16)
      .padding(.vertical, 8)
      .frame(minHeight: 72)
      .contentShape(Rectangle())
    }
    .buttonStyle(.plain)
  }

  private var typeInstead: some View {
    BigButton(title: "Type the address instead", primary: false) { connect.typeAddress() }
  }

  private var nothingFound: some View {
    Page {
      TopButton(title: "Close", action: close)
      PageTitle(text: "No computer found")
      StepRow(number: 1, text: "Is Haptics Studio open on the computer?")
      StepRow(
        number: 2, text: "Are both on the same Wi-Fi? Guest networks often keep devices apart.")
      StepRow(
        number: 3,
        text: "Is network access allowed, on the computer and under Local Network on the phone?")
      StepRow(
        number: 4,
        text: "Still not listed? The Devices panel on the computer shows the address to type.")
    } buttons: {
      BigButton(title: "Look again") { connect.look() }
      typeInstead
    }
  }

  private var refused: some View {
    Page {
      TopButton(title: "Close", action: close)
      PageTitle(text: "Network access is off")
      Paragraph(
        text: Text(
          """
          Without it the phone cannot reach your computer. \
          Turn on Local Network for this app in the phone’s settings.
          """))
      Paragraph(text: Text("Demos, lessons and phone details work without it."))
    } buttons: {
      BigButton(title: "Open settings") {
        if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
      }
      BigButton(title: "Back to the demos", primary: false, action: close)
    }
  }

  private func connecting(_ computer: Computer) -> some View {
    Page {
      TopButton(title: "Back", symbol: "chevron.left") { connect.back() }
      PageTitle(text: "Connecting")
      Paragraph(text: Text(verbatim: String(localized: "Reaching \(computer.name).")))
      ProgressView()
        .frame(maxWidth: .infinity)
    } buttons: {
      typeInstead
    }
  }

  private func unreachable(_ computer: Computer) -> some View {
    Page {
      TopButton(title: "Close", action: close)
      PageTitle(text: "No answer")
      Paragraph(text: Text(verbatim: String(localized: "\(computer.name) did not answer.")))
      StepRow(number: 1, text: "Is Haptics Studio open on the computer?")
      StepRow(
        number: 2, text: "Are both on the same Wi-Fi? Guest networks often keep devices apart.")
    } buttons: {
      BigButton(title: "Try again") { connect.connect(to: computer) }
      typeInstead
    }
  }

  private func lost(_ computer: Computer) -> some View {
    Page {
      TopButton(title: "Close", action: close)
      PageTitle(text: "Connection lost")
      Paragraph(
        text: Text(verbatim: String(localized: "Trying again to reach \(computer.name).")))
    } buttons: {
      BigButton(title: "Back to the demos", primary: false, action: close)
      typeInstead
    }
  }
}
