/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// Inter with tabular figures, at sizes that follow the system's text size.
enum Inter {
  enum Weight: CGFloat {
    case regular = 400
    case medium = 500
    case semibold = 600
  }

  static func uiFont(
    _ size: CGFloat, _ weight: Weight, _ style: UIFont.TextStyle, _ type: DynamicTypeSize
  ) -> UIFont {
    // The weight moves the variable font along its "wght" axis; a named weight does not.
    let weightAxis = 0x7767_6874
    let descriptor = UIFontDescriptor(fontAttributes: [
      .name: "Inter-Regular",
      UIFontDescriptor.AttributeName(rawValue: kCTFontVariationAttribute as String): [
        weightAxis: weight.rawValue
      ],
      .featureSettings: [
        [
          UIFontDescriptor.FeatureKey.type: kNumberSpacingType,
          UIFontDescriptor.FeatureKey.selector: kMonospacedNumbersSelector,
        ]
      ],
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
  @Environment(\.dynamicTypeSize) private var type

  func body(content: Content) -> some View {
    content.font(Font(Inter.uiFont(size, weight, style, type)))
  }
}

extension View {
  func inter(
    _ size: CGFloat, _ weight: Inter.Weight = .regular, _ style: UIFont.TextStyle = .body
  ) -> some View {
    modifier(InterText(size: size, weight: weight, style: style))
  }
}
