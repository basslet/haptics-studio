/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// Settings, as far as the computer: the rest of the tab is a later part.
struct SettingsScreen: View {
  let model: PlayModel
  let desktop: Desktop

  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: 8) {
        PageTitle(text: "Settings")
          .padding(.bottom, 12)
        Text("Computer")
          .inter(14, .semibold, .subheadline)
          .foregroundStyle(Colors.dimText.color)
          .accessibilityAddTraits(.isHeader)
        computer
      }
      .padding(.horizontal, 16)
      .padding(.top, 24)
      .frame(maxWidth: .infinity, alignment: .leading)
    }
    .background(Colors.background.color)
    .foregroundStyle(Colors.text.color)
  }

  private var computer: some View {
    Button {
      model.openConnection()
    } label: {
      HStack(spacing: 12) {
        VStack(alignment: .leading, spacing: 2) {
          if let paired = desktop.paired {
            Text(verbatim: paired.name).inter(17, .semibold, .headline)
            Text(desktop.state.words)
              .inter(15, .regular, .subheadline)
              .foregroundStyle(Colors.dimText.color)
          } else {
            Text("Connect to a computer").inter(17, .semibold, .headline)
          }
        }
        .multilineTextAlignment(.leading)
        .fixedSize(horizontal: false, vertical: true)
        Spacer(minLength: 8)
        Image(systemName: "chevron.right")
          .foregroundStyle(Colors.dimText.color)
          .accessibilityHidden(true)
      }
      .padding(16)
      .frame(minHeight: 56)
      .background(Colors.card.color, in: RoundedRectangle(cornerRadius: 16))
      .contentShape(Rectangle())
    }
    .buttonStyle(.plain)
    .accessibilityIdentifier("computer")
  }
}
