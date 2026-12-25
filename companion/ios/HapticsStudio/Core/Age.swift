/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// The time since the last change, in words and as a screen reader says it.
nonisolated enum Age {
  private enum Unit: Int, CaseIterable {
    // The order decides which unit is picked: largest first.
    case month = 2_592_000
    case week = 604800
    case day = 86400
    case hour = 3600
    case minute = 60
  }

  static func text(seconds: Int) -> LocalizedStringResource {
    if seconds < 2 { return "just now" }
    guard let unit = largest(seconds) else { return "\(seconds) s ago" }
    let count = seconds / unit.rawValue
    return switch unit {
    case .month: ">\(count) months ago"
    case .week: ">\(count) weeks ago"
    case .day: ">\(count) days ago"
    case .hour: ">\(count) h ago"
    case .minute: ">\(count) min ago"
    }
  }

  static func spoken(seconds: Int) -> LocalizedStringResource {
    if seconds < 2 { return "just now" }
    guard let unit = largest(seconds) else { return "\(seconds) seconds ago" }
    let count = seconds / unit.rawValue
    return switch unit {
    case .month: "more than \(count) months ago"
    case .week: "more than \(count) weeks ago"
    case .day: "more than \(count) days ago"
    case .hour: "more than \(count) hours ago"
    case .minute: "more than \(count) minutes ago"
    }
  }

  private static func largest(_ seconds: Int) -> Unit? {
    Unit.allCases.first { seconds >= $0.rawValue }
  }
}
