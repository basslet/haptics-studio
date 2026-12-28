/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// Inter, with tabular figures where a value is shown, at sizes that follow the system's text size.
enum Inter {
  enum Weight: CGFloat {
    case regular = 400
    case medium = 500
    case semibold = 600
  }

  static func uiFont(
    _ size: CGFloat, _ weight: Weight, _ style: UIFont.TextStyle, _ type: DynamicTypeSize,
    tabular: Bool = false
  ) -> UIFont {
    // The weight moves the variable font along its "wght" axis; a named weight does not.
    let weightAxis = 0x7767_6874
    // In Inter the same setting widens the hyphen, so words go without it.
    let figures: [[UIFontDescriptor.FeatureKey: Int]] = [
      [.type: kNumberSpacingType, .selector: kMonospacedNumbersSelector]
    ]
    let descriptor = UIFontDescriptor(fontAttributes: [
      .name: "Inter-Regular",
      UIFontDescriptor.AttributeName(rawValue: kCTFontVariationAttribute as String): [
        weightAxis: weight.rawValue
      ],
      .featureSettings: tabular ? figures : [],
    ])
    let traits = UITraitCollection(preferredContentSizeCategory: UIContentSizeCategory(type))
    return UIFontMetrics(forTextStyle: style).scaledFont(
      for: UIFont(descriptor: descriptor, size: size), compatibleWith: traits)
  }
}

private struct InterText: ViewModifier {
  let size: CGFloat
  let weight: Inter.Weight
  let style: UIFont.TextStyle
  let tabular: Bool
  @Environment(\.dynamicTypeSize) private var type

  func body(content: Content) -> some View {
    content.font(Font(Inter.uiFont(size, weight, style, type, tabular: tabular)))
  }
}

extension View {
  func inter(
    _ size: CGFloat, _ weight: Inter.Weight = .regular, _ style: UIFont.TextStyle = .body,
    tabular: Bool = false
  ) -> some View {
    modifier(InterText(size: size, weight: weight, style: style, tabular: tabular))
  }
}
