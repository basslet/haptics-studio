/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// How far a clip of the project is on the phone.
nonisolated enum ClipLoading: Equatable, Sendable {
  case loading
  case loaded
  case noSound
  /// A piece or an edit could not be loaded; an older version may still play.
  case failed
}

/// Where the connection to the desktop stands. One value, so no two can be true at once.
nonisolated enum ConnectionState: Equatable, Sendable {
  /// Not connected.
  case idle
  /// Looking, with the computers found so far.
  case looking([Computer])
  case connecting(Computer)
  case codeAsked(Computer)
  case codeWrong(Computer)
  case connected(Computer)
  /// Connected to a desktop that lacks `protocol=2`.
  case older(Computer)
  /// The connection dropped; the app tries again by itself.
  case lost(Computer)
  /// The system does not let the app use the local network.
  case refused(Computer)
  case unreachable(Computer)
  /// By the person.
  case disconnected(Computer)

  /// The computer this is about.
  var computer: Computer? {
    switch self {
    case .idle, .looking: nil
    case .connecting(let computer), .codeAsked(let computer), .codeWrong(let computer),
      .connected(let computer), .older(let computer), .lost(let computer),
      .refused(let computer), .unreachable(let computer), .disconnected(let computer):
      computer
    }
  }

  var isConnected: Bool {
    switch self {
    case .connected, .older: true
    default: false
    }
  }
}
