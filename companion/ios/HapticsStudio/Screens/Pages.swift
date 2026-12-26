/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// A full screen: what there is to read, and what there is to press at its end. Where the text
/// is too large for the screen it scrolls as a whole.
struct Page<Content: View, Buttons: View>: View {
  @ViewBuilder var content: Content
  @ViewBuilder var buttons: Buttons

  var body: some View {
    // One view whatever the height: a field keeps the keys when the keyboard or a new line
    // takes room.
    GeometryReader { area in
      ScrollView {
        column
          .frame(maxWidth: 560)
          .frame(maxWidth: .infinity, minHeight: area.size.height, alignment: .top)
      }
      .scrollBounceBehavior(.basedOnSize)
    }
    .background(Colors.background.color.ignoresSafeArea())
    .foregroundStyle(Colors.text.color)
  }

  private var column: some View {
    VStack(alignment: .leading, spacing: 18) {
      content
      Spacer(minLength: 0)
      VStack(spacing: 12) { buttons }
    }
    .padding(.horizontal, 24)
    .padding(.top, 16)
    .padding(.bottom, 16)
  }
}

struct PageTitle: View {
  let text: LocalizedStringResource
  var size: CGFloat = 32

  var body: some View {
    Text(text)
      .inter(size, .semibold, .title1)
      .foregroundStyle(Colors.touch.color)
      .fixedSize(horizontal: false, vertical: true)
      .accessibilityAddTraits(.isHeader)
  }
}

struct Paragraph: View {
  let text: Text
  /// The text of Learn is larger, lighter and more open than that of the way in.
  var isLesson = false

  var body: some View {
    text
      .inter(isLesson ? 18 : 17)
      .lineSpacing(isLesson ? 5 : 0)
      .foregroundStyle(isLesson ? Colors.lessonText.color : Colors.dimText.color)
      .fixedSize(horizontal: false, vertical: true)
  }
}

struct BigButton: View {
  let title: LocalizedStringKey
  var symbol: String?
  var primary = true
  let action: () -> Void

  var body: some View {
    Button(action: action) {
      BigLabel(title: title, symbol: symbol, primary: primary)
    }
    .buttonStyle(.plain)
  }
}

/// How a `BigButton` looks, also where the system owns the button.
struct BigLabel: View {
  let title: LocalizedStringKey
  var symbol: String?
  var primary = true
  @Environment(\.isEnabled) private var isEnabled
  @Environment(\.dynamicTypeSize) private var typeSize

  var body: some View {
    HStack(spacing: 10) {
      // Where the text is large, the words need the width.
      if let symbol, !typeSize.isAccessibilitySize {
        Image(systemName: symbol).accessibilityHidden(true)
      }
      Text(title)
        .multilineTextAlignment(.center)
        .fixedSize(horizontal: false, vertical: true)
    }
    .inter(17, .semibold, .headline)
    .foregroundStyle(
      !isEnabled ? Colors.dimText.color : primary ? Colors.ink.color : Colors.text.color
    )
    .padding(.horizontal, 16)
    .padding(.vertical, 8)
    .frame(maxWidth: .infinity, minHeight: 52)
    .background(
      primary && isEnabled ? Colors.touch.color : Colors.chip.color,
      in: RoundedRectangle(cornerRadius: 12)
    )
    .contentShape(Rectangle())
  }
}

/// "Back" or "Close", at the top of a screen of the way in.
struct TopButton: View {
  let title: LocalizedStringKey
  var symbol: String?
  let action: () -> Void

  var body: some View {
    Button(action: action) {
      HStack(spacing: 6) {
        if let symbol { Image(systemName: symbol).accessibilityHidden(true) }
        Text(title)
      }
      .inter(17, .semibold)
      .frame(minWidth: 64, minHeight: 48, alignment: .leading)
      .contentShape(Rectangle())
    }
    .buttonStyle(.plain)
  }
}

struct StepRow: View {
  let number: Int
  let text: LocalizedStringKey

  var body: some View {
    HStack(alignment: .firstTextBaseline, spacing: 14) {
      Text(verbatim: "\(number)")
        .inter(15, .semibold, .subheadline, tabular: true)
        .frame(minWidth: 28, minHeight: 28)
        .background(Colors.chip.color, in: Circle())
      Text(text)
        .inter(17)
        .fixedSize(horizontal: false, vertical: true)
    }
    .accessibilityElement(children: .combine)
  }
}

/// A line that says what is missing or wrong.
struct NoteLine: View {
  let text: LocalizedStringResource
  let symbol: String
  /// In the colour of this phone's limits.
  var limit = false
  @Environment(\.dynamicTypeSize) private var typeSize

  var body: some View {
    HStack(spacing: 12) {
      // Where the text is large, the words need the width.
      if !typeSize.isAccessibilitySize {
        Image(systemName: symbol)
          .foregroundStyle(limit ? Colors.limit.color : Colors.text.color)
          .accessibilityHidden(true)
      }
      Text(text)
        .inter(15, .regular, .subheadline)
        .fixedSize(horizontal: false, vertical: true)
    }
    .padding(.horizontal, 16)
    .padding(.vertical, 12)
    .frame(maxWidth: .infinity, alignment: .leading)
    .background(Colors.chip.color, in: RoundedRectangle(cornerRadius: 14))
    .overlay(RoundedRectangle(cornerRadius: 14).stroke(limit ? Colors.limit.color : .clear))
  }
}

/// A computer with a clip on it, and the phone beside it. Only a picture.
struct Illustration: View {
  var body: some View {
    Canvas { context, size in
      let unit = size.width / 300
      func rect(_ x: CGFloat, _ y: CGFloat, _ width: CGFloat, _ height: CGFloat) -> CGRect {
        CGRect(x: x * unit, y: y * unit, width: width * unit, height: height * unit)
      }
      func point(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: x * unit, y: y * unit) }
      func box(_ rect: CGRect, _ radius: CGFloat, _ line: Color) {
        let path = Path(roundedRect: rect, cornerRadius: radius * unit)
        context.fill(path, with: .color(Colors.ink.color))
        context.stroke(path, with: .color(line), lineWidth: 2 * unit)
      }
      box(rect(24, 6, 190, 122), 8, Color(white: 0.56))
      var base = Path()
      base.addLines([point(6, 134), point(232, 134), point(220, 146), point(18, 146)])
      context.fill(base, with: .color(Color(white: 0.365)))
      let heights: [CGFloat] = [
        0, 2, 6, 16, 10, 34, 28, 46, 36, 50, 30, 24, 14, 18, 40, 20, 78, 34, 56, 40, 22, 10, 4, 0,
      ]
      var wave = Path()
      wave.addLines(
        [point(40, 112)]
          + heights.enumerated().map {
            point(40 + CGFloat($0.offset) * 7, 112 - $0.element * 0.85)
          })
      context.fill(wave, with: .color(Colors.hues[0].color.opacity(0.5)))
      context.stroke(wave, with: .color(Colors.hues[0].color), lineWidth: 2 * unit)
      box(rect(224, 40, 66, 122), 13, Colors.text.color)
      context.fill(Path(ellipseIn: rect(240, 87, 34, 34)), with: .color(Colors.touch.color))
    }
    .aspectRatio(300 / 168, contentMode: .fit)
    .frame(maxWidth: 310)
    .frame(maxWidth: .infinity)
    .accessibilityHidden(true)
  }
}
