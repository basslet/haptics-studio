/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The three tabs.
struct AppShell: View {
  @Bindable var model: PlayModel
  @Environment(\.scenePhase) private var scenePhase

  var body: some View {
    GeometryReader { window in
      // An unfolded phone: the clip list stands beside Play. The screen's shorter side counts,
      // so what the system keeps at its edges belongs to it.
      let edges = window.safeAreaInsets
      let wide =
        min(
          window.size.width + edges.leading + edges.trailing,
          window.size.height + edges.top + edges.bottom) >= Constants.unfoldedSide
      TabView(selection: $model.tab) {
        PlayScreen(model: model, wide: wide)
          .tabItem { Label("Play", systemImage: "play.circle") }
          .tag(PlayModel.Tab.play)
        EmptyTab(title: "Learn")
          .tabItem { Label("Learn", systemImage: "book") }
          .tag(PlayModel.Tab.learn)
        EmptyTab(title: "Settings")
          .tabItem { Label("Settings", systemImage: "slider.horizontal.3") }
          .tag(PlayModel.Tab.settings)
      }
    }
    .ignoresSafeArea(.keyboard)
    .tint(Colors.touch.color)
    .preferredColorScheme(.dark)
    .onChange(of: scenePhase) { _, phase in
      if phase == .background { model.leave() }
    }
  }
}

/// A tab whose part is still to come.
private struct EmptyTab: View {
  let title: LocalizedStringKey

  var body: some View {
    Text(title)
      .inter(30, .semibold, .title1)
      .foregroundStyle(Colors.touch.color)
      .accessibilityAddTraits(.isHeader)
      .padding(24)
      .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
      .background(Colors.background.color)
  }
}
