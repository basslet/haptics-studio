/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// The computer this phone was paired with, by its address and name and nothing else, and
/// whether the person ended the connection to it. Without `defaults` nothing is kept.
nonisolated struct PairedComputer {
  let defaults: UserDefaults?

  var computer: Computer? {
    get {
      guard let kept = defaults?.dictionary(forKey: "computer"),
        let name = kept["name"] as? String, let host = kept["host"] as? String,
        let port = kept["port"] as? Int
      else { return nil }
      return Computer(name: name, host: host, port: port)
    }
    nonmutating set {
      defaults?.set(
        newValue.map { ["name": $0.name, "host": $0.host, "port": $0.port] as [String: Any] },
        forKey: "computer")
    }
  }

  /// By the person: then the app does not connect by itself.
  var isOff: Bool {
    get { defaults?.bool(forKey: "disconnected") ?? false }
    nonmutating set { defaults?.set(newValue, forKey: "disconnected") }
  }
}
