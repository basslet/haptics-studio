/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The licences of what the app carries.
struct LicencesScreen: View {
  let model: PlayModel

  var body: some View {
    ScrollView {
      VStack(spacing: 0) {
        ForEach(Licence.all, id: \.self) { licence in
          if licence != Licence.all.first { Divider() }
          Button {
            model.settingsPath.append(.licence(licence))
          } label: {
            HStack(spacing: 12) {
              Text(verbatim: licence.name)
                .inter(17)
                .multilineTextAlignment(.leading)
                .fixedSize(horizontal: false, vertical: true)
              Spacer(minLength: 8)
              Image(systemName: "chevron.right")
                .foregroundStyle(Colors.dimText.color)
                .accessibilityHidden(true)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .frame(minHeight: 56)
            .contentShape(Rectangle())
          }
          .buttonStyle(.plain)
        }
      }
      .background(Colors.card.color, in: RoundedRectangle(cornerRadius: 16))
      .padding(16)
      .column()
    }
    .foregroundStyle(Colors.text.color)
    .backBar("Settings", Text("Licences"))
  }
}

/// One licence text, as its file has it.
struct LicenceScreen: View {
  let licence: Licence

  var body: some View {
    ScrollView {
      // The test of the licences reads every file.
      Text(verbatim: (try? licence.text()) ?? "")
        .inter(14, .regular, .footnote)
        .foregroundStyle(Colors.dimText.color)
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .column()
    }
    .backBar("Licences", Text(verbatim: licence.name))
  }
}
