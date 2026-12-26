/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// Where the desktop app is. Both buttons leave to the system; the text is whole without them.
struct MakeYourOwnScreen: View {
  @Environment(\.openURL) private var openURL

  var body: some View {
    Page {
      Illustration()
      PageTitle(text: "Make your own")
      Paragraph(
        text: Text(
          """
          Haptics Studio is a free, open-source app for Mac and Windows. Start from a sound \
          or draw a clip by hand, and feel every change on this phone. Its tutorials go on \
          where these lessons end.
          """), isLesson: true)
    } buttons: {
      ShareLink(item: Links.download) {
        BigLabel(title: "Send the link to your computer", symbol: "square.and.arrow.up")
      }
      .buttonStyle(.plain)
      BigButton(title: "Open the download page", symbol: "arrow.up.right", primary: false) {
        openURL(Links.download)
      }
    }
    .backBar("Learn", Text(verbatim: ""))
    .toolbar(.hidden, for: .tabBar)
  }
}
