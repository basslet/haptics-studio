/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Observation

/// The three simpler phones as the person has set them, kept over a restart.
@Observable final class SimplerPhones {
  private static let selectedKey = "simplerPhone"

  /// The one that is on, or `nil` for off.
  var selected: Simpler.Phone? {
    didSet { defaults.set(selected?.rawValue, forKey: Self.selectedKey) }
  }
  private var changed: [Simpler.Phone: Settings] = [:]
  @ObservationIgnored private let defaults: UserDefaults

  init(_ defaults: UserDefaults = .standard) {
    self.defaults = defaults
    selected = defaults.string(forKey: Self.selectedKey).flatMap(Simpler.Phone.init)
    for phone in Simpler.Phone.allCases {
      changed[phone] = defaults.data(forKey: Self.key(phone))
        .flatMap { try? JSONDecoder().decode(Settings.self, from: $0) }
    }
  }

  var active: Settings? { selected.map(settings) }

  /// Whether Reset would change something about the one that is on.
  var isChanged: Bool { selected.map { settings($0) != Simpler.preset($0, for: .ahap) } ?? false }

  func settings(_ phone: Simpler.Phone) -> Settings {
    changed[phone] ?? Simpler.preset(phone, for: .ahap)
  }

  /// Keeps the settings of the one that is on.
  func set(_ settings: Settings) {
    guard let selected, let data = try? JSONEncoder().encode(settings) else { return }
    changed[selected] = settings
    defaults.set(data, forKey: Self.key(selected))
  }

  func reset() {
    guard let selected else { return }
    changed[selected] = nil
    defaults.removeObject(forKey: Self.key(selected))
  }

  private static func key(_ phone: Simpler.Phone) -> String { "simplerPhone.\(phone.rawValue)" }
}
