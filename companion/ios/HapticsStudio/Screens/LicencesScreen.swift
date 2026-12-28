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
          LinkRow(title: Text(verbatim: licence.name)) {
            model.push(.licence(licence), on: .licences)
          }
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

/// One licence text: the words of its file, with each paragraph on one line.
struct LicenceScreen: View {
  let licence: Licence

  var body: some View {
    ScrollView {
      // The test of the licences reads every file.
      Text(verbatim: Licence.unwrapped((try? licence.text()) ?? ""))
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
