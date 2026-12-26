/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Observation

/// The first start: a clip to feel, then the choice between a computer and the demos. Once.
@Observable final class Welcome {
  enum Screen { case feel, choose }
  static let key = "welcomed"

  private(set) var screen: Screen?
  private(set) var isFelt = false
  @ObservationIgnored private let defaults: UserDefaults

  init(_ defaults: UserDefaults = .standard) {
    self.defaults = defaults
    screen = defaults.bool(forKey: Self.key) ? nil : .feel
  }

  func press() { isFelt = true }

  func next(isPaired: Bool = false) {
    defaults.set(true, forKey: Self.key)
    screen = isPaired ? nil : .choose
  }

  func done() { screen = nil }

  /// Asked for in Settings; what is kept stays.
  func again() {
    isFelt = false
    screen = .feel
  }
}
