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
    Licence(name: String(localized: "Libraries of the Haptics SDK"), file: "haptics-sdk.txt"),
    Licence(name: "Socket.IO client", file: "socket.io-client-swift.txt"),
    Licence(name: "Starscream", file: "starscream.txt"),
  ]

  /// `text` with the lines of each paragraph joined, as a phone shows it. No word changes.
  static func unwrapped(_ text: String) -> String {
    let lines = text.split(separator: "\n", omittingEmptySubsequences: false)
    var shown = String(lines.first ?? "")
    for (above, line) in zip(lines, lines.dropFirst()) {
      if continues(above, line) {
        shown += " " + line.trimmingCharacters(in: .whitespaces)
      } else {
        shown += "\n" + line
      }
    }
    return shown
  }

  /// Whether `line` only stands below `above` because the file is wrapped there.
  private static func continues(_ above: Substring, _ line: Substring) -> Bool {
    guard let word = line.split(separator: " ").first, !above.allSatisfy(\.isWhitespace) else {
      return false
    }
    // As deep as only a centred heading stands.
    let centred = String(repeating: " ", count: 16)
    if [above, line].contains(where: { $0.hasPrefix(centred) || $0.allSatisfy { $0 == "-" } }) {
      return false
    }
    // A list item, a copyright notice or a rule of dashes begins a line of its own.
    let own = /\s*((\([a-z]\)|\d+[.)]|[A-Z]\.)\s|Copyright (\(c\)|[0-9{])|-+\s*$)/
    // Wrapped: the next word would have made it long. A longer line was never wrapped.
    let withNextWord = above.count + 1 + word.count
    return above.count <= 90 && withNextWord > 58 && line.prefixMatch(of: own) == nil
  }

  func text(in folder: URL = Bundle.main.bundleURL) throws -> String {
    try String(contentsOf: folder.appending(path: file), encoding: .utf8)
  }
}
