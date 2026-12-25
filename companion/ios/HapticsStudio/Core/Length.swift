/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// The length of a clip in words.
nonisolated enum Length {
  /// What Play shows; `elapsedMs` is `nil` when nothing plays.
  static func text(lengthMs: Int, elapsedMs: Double?) -> LocalizedStringResource {
    guard lengthMs > 0 else { return "no haptics yet" }
    guard lengthMs >= 1000, let elapsedMs else { return written(lengthMs) }
    let elapsed = seconds(min(elapsedMs, Double(lengthMs)))
    return "\(elapsed) of \(seconds(Double(lengthMs))) s"
  }

  /// What the clip list shows.
  static func listText(lengthMs: Int) -> LocalizedStringResource {
    lengthMs > 0 ? written(lengthMs) : "Empty"
  }

  private static func written(_ lengthMs: Int) -> LocalizedStringResource {
    lengthMs < 1000 ? "\(lengthMs) ms" : "\(seconds(Double(lengthMs))) s"
  }

  /// One decimal, halves up, with a point whatever the region: the app is in English.
  private static func seconds(_ ms: Double) -> String {
    let tenths = Int(((ms + 50) / 100).rounded(.down))
    return "\(tenths / 10).\(tenths % 10)"
  }
}
