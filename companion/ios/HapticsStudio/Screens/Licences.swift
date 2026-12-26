/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// A licence text the app carries as a file.
struct Licence: Hashable {
  let name: String
  /// Where it is in the app bundle.
  let file: String

  /// A library is under its package's name, which a test holds against the resolved packages.
  static let all = [
    Licence(name: "Haptics Studio", file: "LICENSE"),
    Licence(name: String(localized: "Demo and lesson clips"), file: "clips/LICENSE.txt"),
    Licence(name: "Inter", file: "OFL.txt"),
    Licence(name: "Socket.IO client", file: "socket.io-client-swift.txt"),
    Licence(name: "Starscream", file: "starscream.txt"),
  ]

  func text(in folder: URL = Bundle.main.bundleURL) throws -> String {
    try String(contentsOf: folder.appending(path: file), encoding: .utf8)
  }
}
