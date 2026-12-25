/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// A computer that runs the desktop app.
nonisolated struct Computer: Equatable, Sendable {
  var name: String
  var host: String
  var port: Int
}

nonisolated enum AddressError: Error, Equatable {
  case empty
  case port
  case ipv4
  /// Not a name or an IPv4 address: a URL, an IPv6 address, spaces.
  case form
  /// A name with dots that does not end in `.local`: the app may not open a plain connection to it.
  case domain
}

nonisolated enum Address {
  static let desktopPort = 9999

  /// The port the app was started with, `-desktopPort <n>`; only debug builds take it.
  static func defaultPort(_ defaults: UserDefaults = .standard) -> Int {
    #if DEBUG
      let port = defaults.integer(forKey: "desktopPort")
      if isPort(port) { return port }
    #endif
    return desktopPort
  }

  static func isPort(_ port: Int) -> Bool { (1...65535).contains(port) }

  /// A typed address: a name or an IPv4 address, with or without `:port`.
  static func parse(_ text: String, defaultPort: Int = defaultPort()) throws(AddressError)
    -> Computer
  {
    let typed = text.trimmingCharacters(in: .whitespacesAndNewlines)
    // A URL is named for what it is, not for its colon.
    guard !typed.contains("/") else { throw .form }
    let parts =
      typed
      .split(separator: ":", omittingEmptySubsequences: false).map(String.init)
    guard let host = parts.first, !host.isEmpty else { throw .empty }
    guard parts.count <= 2 else { throw .form }
    var port = defaultPort
    if parts.count == 2 {
      guard let typed = Int(parts[1]), isPort(typed) else { throw .port }
      port = typed
    }
    try check(host)
    return Computer(name: host, host: host, port: port)
  }

  private static func check(_ host: String) throws(AddressError) {
    if host.allSatisfy({ "0123456789.".contains($0) }) {
      let numbers = host.split(separator: ".", omittingEmptySubsequences: false)
      guard numbers.count == 4, numbers.allSatisfy({ UInt8($0) != nil }) else { throw .ipv4 }
      return
    }
    var labels = host.split(separator: ".", omittingEmptySubsequences: false)
    // A closing dot, as in "studio.local.".
    if labels.count > 2, labels.last?.isEmpty == true { labels.removeLast() }
    let isLabel = { (label: Substring) in
      !label.isEmpty && label.count <= 63 && !label.hasPrefix("-") && !label.hasSuffix("-")
        && label.allSatisfy { $0.isASCII && ($0.isLetter || $0.isNumber || "-_".contains($0)) }
    }
    guard host.count <= 253, labels.allSatisfy(isLabel) else { throw .form }
    guard labels.count == 1 || labels.last?.lowercased() == "local" else { throw .domain }
  }
}
