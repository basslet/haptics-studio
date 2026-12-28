/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The first start, then the three tabs.
struct RootScreen: View {
  let model: PlayModel
  let pairing: Pairing
  let welcome: Welcome
  @Environment(\.scenePhase) private var scenePhase

  var body: some View {
    Group {
      if welcome.screen == nil {
        AppShell(model: model, pairing: pairing) {
          model.tab = .play
          welcome.again()
        }
      } else {
        StartScreens(model: model, welcome: welcome)
      }
    }
    .onChange(of: welcome.screen == .feel, initial: true) { _, isAtStart in
      model.isAtStart = isAtStart
    }
    .tint(Colors.touch.color)
    .preferredColorScheme(.dark)
    .onChange(of: scenePhase) { _, phase in
      if phase == .background { model.leave() }
    }
  }
}

/// The three tabs, with the connection panel over them and the way to a computer.
struct AppShell: View {
  @Bindable var model: PlayModel
  let pairing: Pairing
  /// Brings the first start back.
  var showStart: () -> Void = {}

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
        LearnScreen(model: model)
          .tabItem { Label("Learn", systemImage: "book") }
          .tag(PlayModel.Tab.learn)
        SettingsScreen(model: model, desktop: pairing.desktop, showStart: showStart)
          .tabItem { Label("Settings", systemImage: "slider.horizontal.3") }
          .tag(PlayModel.Tab.settings)
      }
      .accessibilityHidden(model.panel == .connect)
      .overlay { ConnectionPanel(model: model, desktop: pairing.desktop) }
    }
    .ignoresSafeArea(.keyboard)
    .sheet(isPresented: connecting) {
      ConnectScreens(connect: pairing.connect) { model.panel = nil }
        .presentationDragIndicator(.visible)
        .presentationBackground(Colors.background.color)
        .onAppear { pairing.connect.begin() }
        .onDisappear { pairing.connect.close() }
    }
  }

  private var connecting: Binding<Bool> {
    Binding(
      get: { model.panel == .pair },
      set: { if !$0, model.panel == .pair { model.panel = nil } })
  }
}
