/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import CoreHaptics
import UIKit

/// What the system says about this phone and its haptics, and nothing it does not say.
struct PhoneReport: Equatable {
  var model: String
  var system: String
  var isLowPower: Bool
  var hasHaptics: Bool
  var hasHapticAudio: Bool
  /// The limits of a parameter; `nil` where the system gives none.
  var intensity: ClosedRange<Float>?
  var sharpness: ClosedRange<Float>?

  /// "iPhone" or "iPad": the system names no model beyond that.
  static var modelName: String { UIDevice.current.model }

  /// `hasHaptics` is what the motor reports.
  static func read(hasHaptics: Bool) -> PhoneReport {
    let hardware = CHHapticEngine.capabilitiesForHardware()
    func limits(_ parameter: CHHapticEvent.ParameterID) -> ClosedRange<Float>? {
      guard hasHaptics,
        let found = try? hardware.attributes(
          forEventParameter: parameter, eventType: .hapticContinuous),
        found.minValue <= found.maxValue
      else { return nil }
      return found.minValue...found.maxValue
    }
    var report = PhoneReport(
      model: modelName,
      system: "\(UIDevice.current.systemName) \(UIDevice.current.systemVersion)",
      isLowPower: ProcessInfo.processInfo.isLowPowerModeEnabled, hasHaptics: hasHaptics,
      hasHapticAudio: hardware.supportsAudio, intensity: limits(.hapticIntensity),
      sharpness: limits(.hapticSharpness))
    #if DEBUG
      // For the picture: what a phone reports, which a simulator does not.
      if UserDefaults.standard.bool(forKey: "uiTest"), hasHaptics {
        (report.hasHapticAudio, report.intensity, report.sharpness) = (true, 0...1, 0...1)
      }
    #endif
    return report
  }

  static func words(_ limits: ClosedRange<Float>?) -> String {
    guard let limits else { return String(localized: "Unknown") }
    let bounds = [limits.lowerBound, limits.upperBound].map {
      Double($0).formatted(.number.precision(.fractionLength(0...2)))
    }
    return String(localized: "\(bounds[0]) to \(bounds[1])")
  }
}
