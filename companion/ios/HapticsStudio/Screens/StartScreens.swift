/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The first start: one clip to feel at once, then the computer or the demos.
struct StartScreens: View {
  let model: PlayModel
  let welcome: Welcome

  var body: some View {
    switch welcome.screen {
    case .feel: FeelScreen(model: model, welcome: welcome)
    case .choose, nil: ChooseScreen(model: model, welcome: welcome)
    }
  }
}

private struct FeelScreen: View {
  /// The demo the first press plays.
  private static let clip = "rowing"

  let model: PlayModel
  let welcome: Welcome
  /// Play's clip before this screen, which may be shown again later.
  @State private var before: String?

  var body: some View {
    ViewThatFits(in: .vertical) {
      column(button: nil)
      ScrollView { column(button: 200) }
    }
    .background(Colors.background.color.ignoresSafeArea())
    .foregroundStyle(Colors.text.color)
    .onAppear {
      before = model.openID
      model.open(Self.clip)
    }
    .onDisappear {
      model.leave()
      if let before { model.open(before) }
    }
  }

  /// `button` fixes the size of the button where the screen scrolls.
  private func column(button: CGFloat?) -> some View {
    VStack(alignment: .leading, spacing: 12) {
      HStack {
        Image("Bird")
          .resizable()
          .frame(width: 118, height: 118)
          .padding(.leading, -24)
          .accessibilityLabel(Text("Haptics Studio"))
        Spacer(minLength: 8)
        next
      }
      Text("Press the button.\nThis is haptics.")
        .inter(40, .semibold, .largeTitle)
        .foregroundStyle(Colors.touch.color)
        .fixedSize(horizontal: false, vertical: true)
        .accessibilityAddTraits(.isHeader)
      if model.forcedVolumeZero ?? model.player.isVolumeZero {
        NoteLine(
          text: "Your volume is off. Turn it up with the side buttons to hear the clip too.",
          symbol: "speaker.slash")
      }
      feel(button: button)
        // Its bars reach up behind the words.
        .zIndex(-1)
    }
    .padding(.horizontal, 24)
  }

  private var next: some View {
    Button {
      welcome.next()
    } label: {
      Text(welcome.isFelt ? "Continue" : "Skip")
        .inter(16, .semibold, .headline)
        .foregroundStyle(welcome.isFelt ? Colors.ink.color : Colors.text.color)
        .padding(.horizontal, 20)
        .frame(minWidth: 64, minHeight: 48)
        .background(welcome.isFelt ? Colors.touch.color : .clear, in: Capsule())
        .contentShape(Capsule())
    }
  }

  private func feel(button: CGFloat?) -> some View {
    GeometryReader { area in
      let diameter = button ?? max(96, min(240, area.size.width * 0.7, area.size.height - 16))
      let side = diameter * 2.5
      ZStack {
        LiveRing(model: model, voice: .play, style: .start)
          .frame(width: side, height: side)
          .allowsHitTesting(false)
        PlayButton(model: model, voice: .play, diameter: diameter, caption: model.clip?.name)
      }
      .frame(width: diameter, height: diameter)
      .position(x: area.size.width / 2, y: area.size.height - diameter / 2 - 16)
    }
    .frame(minHeight: button.map { $0 + 120 } ?? 200)
    .onChange(of: model.playing) { if model.playing == .play { welcome.press() } }
  }
}

private struct ChooseScreen: View {
  let model: PlayModel
  let welcome: Welcome

  var body: some View {
    Page {
      Illustration()
        .padding(.top, 24)
      PageTitle(text: "Feel your clips while you edit", size: 36)
      Paragraph(
        text: Text(
          """
          Pair this phone with Haptics Studio on your computer, or start with the demos. \
          You can pair at any time.
          """))
    } buttons: {
      BigButton(title: "Connect to a computer") {
        welcome.done()
        model.openConnection()
      }
      BigButton(title: "Try the demos", primary: false) { welcome.done() }
    }
  }
}
