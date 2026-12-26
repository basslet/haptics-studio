/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

nonisolated struct RGB: Equatable, Sendable {
  let red: Double
  let green: Double
  let blue: Double

  init(_ hex: Int) {
    red = Double(hex >> 16 & 0xFF) / 255
    green = Double(hex >> 8 & 0xFF) / 255
    blue = Double(hex & 0xFF) / 255
  }

  var color: Color { Color(.sRGB, red: red, green: green, blue: blue) }
}

/// The colours of the design, "Colours mean the same everywhere".
nonisolated enum Colors {
  static let background = RGB(0x18191A)
  static let card = RGB(0x242526)
  static let chip = RGB(0x2F3031)
  static let ground = RGB(0x272727)

  static let text = RGB(0xE4E6EB)
  static let dimText = RGB(0xA9ACB2)
  static let lessonText = RGB(0xC3C6CC)
  /// A label on `touch` or on `selected`.
  static let ink = background
  static let touch = RGB(0xFFFFFF)

  /// Low and high frequency draw shapes, never text.
  static let low = RGB(0x6178FD)
  static let high = RGB(0xFF66BF)
  static let emphasis = RGB(0xA8BEFF)
  static let selected = low
  static let limit = RGB(0xFFBE00)

  /// The hues of the ring's bars, 0 to 5.
  static let hues = [low, RGB(0x8174F1), RGB(0xA071E4), RGB(0xC06DD8), RGB(0xDF6ACB), high]
}
