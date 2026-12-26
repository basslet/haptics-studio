/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// Learn: two lessons that are played, and the way to the desktop app. One column, also
/// unfolded.
struct LearnScreen: View {
  @Bindable var model: PlayModel
  @Environment(\.dynamicTypeSize) private var typeSize

  var body: some View {
    NavigationStack(path: $model.learnPath) {
      cards
        .toolbar(.hidden, for: .navigationBar)
        .backSwipe()
        .navigationDestination(for: LearnRoute.self) { route in
          switch route {
          case .step(let lesson, let index):
            LessonScreen(model: model, lesson: lesson, index: index)
          case .makeYourOwn:
            MakeYourOwnScreen()
          }
        }
    }
  }

  private var cards: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: 12) {
        PageTitle(text: "Learn")
          .padding(.horizontal, 8)
          .padding(.bottom, 8)
        ForEach(Lesson.allCases, id: \.self) { lesson in
          card(lesson.title, lesson.subtitle, .step(lesson, 0)) { art(lesson) }
            .accessibilityIdentifier("learn.\(lesson)")
        }
        card("Make your own", "Get the desktop app", .makeYourOwn) {
          Illustration().frame(width: 190).offset(x: 36)
        }
        .accessibilityIdentifier("learn.own")
      }
      .padding(16)
      .column()
    }
    .background(Colors.background.color)
    .foregroundStyle(Colors.text.color)
  }

  @ViewBuilder private func art(_ lesson: Lesson) -> some View {
    switch lesson {
    case .basics:
      if let clip = model.library.first(where: { $0.id == "changing" }) {
        LessonBars(model: model, clip: clip)
          .frame(height: 84)
      }
    case .tips:
      if let clip = model.library.first(where: { $0.id == "oar" }) {
        Canvas { context, size in
          let ring = Ring(shape: clip.shape, mode: .oneshot)
          RingDrawing.draw(ring, lit: nil, style: .large, in: context, size: size)
        }
        .frame(width: 168, height: 168)
      }
    }
  }

  private func card(
    _ title: LocalizedStringResource, _ subtitle: LocalizedStringResource, _ route: LearnRoute,
    @ViewBuilder art: () -> some View
  ) -> some View {
    Button {
      model.push(route, on: nil)
    } label: {
      HStack(spacing: 12) {
        VStack(alignment: .leading, spacing: 8) {
          Text(title).inter(24, .semibold, .title2)
          Text(subtitle)
            .inter(15, .regular, .subheadline)
            .foregroundStyle(Colors.dimText.color)
        }
        .multilineTextAlignment(.leading)
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        // Where the text is large, the words need the width.
        if !typeSize.isAccessibilitySize {
          art().frame(width: 152).accessibilityHidden(true)
        }
      }
      .padding(20)
      .frame(minHeight: 168)
      .background(Colors.card.color)
      .clipShape(RoundedRectangle(cornerRadius: 16))
      .contentShape(Rectangle())
    }
    .buttonStyle(.plain)
  }
}

extension View {
  /// The one column of a screen that stays one column on a wide window.
  func column() -> some View {
    frame(maxWidth: 560).frame(maxWidth: .infinity)
  }
}
