/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// Inter with tabular figures, at sizes that follow the system's text size.
enum Inter {
  /// The named instances of the variable font.
  enum Weight: String {
    case regular = "Inter-Regular"
    case medium = "Inter-Regular_Medium"
    case semibold = "Inter-Regular_SemiBold"
  }

  static func font(_ size: CGFloat, _ weight: Weight = .regular, _ style: Font.TextStyle = .body)
    -> Font
  {
    Font.custom(weight.rawValue, size: size, relativeTo: style).monospacedDigit()
  }
}
