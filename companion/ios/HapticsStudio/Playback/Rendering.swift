// SPDX-License-Identifier: MIT

import Foundation
import HapticsSDK

nonisolated extension Shape {
  /// The clip as the Haptics SDK renders it for Core Haptics: `continuous`, and `transients` where
  /// it has emphasis, each an AHAP pattern. `nil` when the SDK does not take the clip.
  func ahap() -> [String: Any]? {
    guard lengthMs > 0, let json = try? JSONEncoder().encode(Haptic(self)),
      let text = haptics_render(String(decoding: json, as: UTF8.self), "ahap")
    else { return nil }
    defer { haptics_free(text) }
    return try? JSONSerialization.jsonObject(with: Data(bytes: text, count: strlen(text)))
      as? [String: Any]
  }
}
