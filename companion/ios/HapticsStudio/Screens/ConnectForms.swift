/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// Typing the address: an equal way in.
struct AddressScreen: View {
  @Bindable var connect: ConnectModel
  @FocusState private var typing: Bool

  var body: some View {
    Page {
      TopButton(title: "Back", symbol: "chevron.left") { connect.look() }
      PageTitle(text: "Type the address")
      VStack(alignment: .leading, spacing: 0) {
        Paragraph(
          text: Text(
            "The Devices panel in Haptics Studio shows it. So do the computer’s network settings:"))
        Place(text: "**Mac:** System Settings, Wi-Fi, Details")
        Place(text: "**Windows:** Settings, Network, Wi‑Fi properties")
      }
      Field(label: "Address", focus: { typing = true }) {
        TextField(String(), text: $connect.address)
          .inter(24, .semibold, .title2, tabular: true)
          // Digits and the dot at once, letters one key away.
          .keyboardType(.numbersAndPunctuation)
          .textInputAutocapitalization(.never)
          .autocorrectionDisabled()
          .submitLabel(.go)
          .onSubmit { connect.connectTyped() }
          .focused($typing)
          .accessibilityLabel(Text("Address"))
          .accessibilityIdentifier("address")
      }
      if let problem = connect.problem {
        NoteLine(text: problem.words, symbol: "exclamationmark.circle", limit: true)
          .accessibilityIdentifier("problem")
      }
      BigButton(title: "Connect") { connect.connectTyped() }
    } buttons: {
    }
  }
}

/// Where a computer shows its address, the system it is for in bold: the app's font does not
/// embolden by itself.
private struct Place: View {
  let text: LocalizedStringResource
  @Environment(\.dynamicTypeSize) private var type

  var body: some View {
    var words = AttributedString(localized: text)
    for run in words.runs
    where run.inlinePresentationIntent?.contains(.stronglyEmphasized) == true {
      words[run.range].font = Font(Inter.uiFont(17, .semibold, .body, type))
      words[run.range].foregroundColor = Colors.touch.color
    }
    return Paragraph(text: Text(words))
  }
}

/// The four digits the computer shows.
struct CodeScreen: View {
  @Bindable var connect: ConnectModel
  let computer: Computer
  let wrong: Bool
  @FocusState private var typing: Bool
  /// What the field shows. The system's field does not take back what is refused while it is
  /// being set, so the code is filtered from here.
  @State private var typed = ""

  var body: some View {
    Page {
      TopButton(title: "Back", symbol: "chevron.left") { connect.back() }
      PageTitle(text: "Enter the code")
      Paragraph(
        text: Text(
          verbatim: String(
            localized: "\(computer.name) shows four digits. You need them once.")))
      Field(label: "Code", focus: { typing = true }) {
        TextField(String(), text: $typed)
          .inter(44, .semibold, .largeTitle, tabular: true)
          .kerning(18)
          .multilineTextAlignment(.center)
          .keyboardType(.numberPad)
          .textContentType(.oneTimeCode)
          .focused($typing)
          .accessibilityLabel(Text("Code"))
          .accessibilityIdentifier("code")
      }
      if wrong {
        NoteLine(
          text: "That code is not right. Type it again.", symbol: "exclamationmark.circle",
          limit: true)
      }
      BigButton(title: "Connect") { connect.submit() }
        .disabled(connect.code.count < 4)
    } buttons: {
    }
    .onAppear {
      typed = connect.code
      typing = true
    }
    .onChange(of: typed) {
      connect.code = typed
      if typed != connect.code { typed = connect.code }
    }
    .onChange(of: connect.code) { typed = connect.code }
    .onChange(of: wrong) {
      if wrong {
        typing = true
        AccessibilityNotification.Announcement(
          String(localized: "That code is not right. Type it again.")
        ).post()
      }
    }
  }
}

/// A field under its name.
private struct Field<Input: View>: View {
  let label: LocalizedStringKey
  /// The whole box takes a finger: the system's field is only as high as its text.
  let focus: () -> Void
  @ViewBuilder let input: Input

  var body: some View {
    VStack(alignment: .leading, spacing: 8) {
      Text(label)
        .inter(15, .regular, .subheadline)
        .foregroundStyle(Colors.dimText.color)
        .accessibilityHidden(true)
      input
        .foregroundStyle(Colors.touch.color)
        .padding(.horizontal, 20)
        .padding(.vertical, 8)
        .frame(minHeight: 64)
        .background(Colors.card.color, in: RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(Color(white: 0.56)))
        .contentShape(RoundedRectangle(cornerRadius: 14))
        .onTapGesture(perform: focus)
    }
  }
}
