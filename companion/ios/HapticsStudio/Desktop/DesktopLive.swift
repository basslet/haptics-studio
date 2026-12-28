/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Network
import UIKit

/// `Desktop` with the network, and what wakes it.
extension Desktop {
  /// What the desktop learns about the phone. The id is random, made once and kept.
  static func params(_ defaults: UserDefaults = .standard) -> [String: String] {
    let key = "deviceId"
    let id = defaults.string(forKey: key) ?? UUID().uuidString
    defaults.set(id, forKey: key)
    return [
      "deviceId": id, "name": UIDevice.current.name, "model": UIDevice.current.model,
      "version": "1.0.0", "protocol": "2",
    ]
  }

  static func live(defaults: UserDefaults = .standard) -> Desktop {
    let desktop = Desktop(
      finder: UDPFinder(), cache: ClipCache(),
      makeLink: { SocketLink(to: $0, params: params(defaults)) },
      refusal: askWhetherRefused, memory: PairedComputer(defaults: defaults))
    desktop.wakeWithSystem()
    return desktop
  }

  /// TN3179: a connection the system keeps off the local network names that as the reason.
  private static func askWhetherRefused(
    _ computer: Computer, answer: @escaping @MainActor (Bool) -> Void
  ) {
    guard let port = NWEndpoint.Port(rawValue: UInt16(exactly: computer.port) ?? 0) else { return }
    let connection = NWConnection(host: NWEndpoint.Host(computer.host), port: port, using: .tcp)
    connection.stateUpdateHandler = { [weak connection] state in
      // The connection runs on the main queue.
      MainActor.assumeIsolated {
        switch state {
        case .waiting:
          answer(connection?.currentPath?.unsatisfiedReason == .localNetworkDenied)
          connection?.cancel()
        case .ready, .failed:
          connection?.cancel()
        default:
          break
        }
      }
    }
    connection.start(queue: .main)
  }

  private func wakeWithSystem() {
    // Both live as long as the app does: there is one `Desktop`.
    NotificationCenter.default.addObserver(
      forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main
    ) { @Sendable [weak self] _ in
      MainActor.assumeIsolated { self?.wake() }
    }
    let monitor = NWPathMonitor()
    monitor.pathUpdateHandler = { @Sendable [weak self] path in
      guard path.status == .satisfied else { return }
      Task { @MainActor in self?.wake() }
    }
    monitor.start(queue: .global(qos: .utility))
  }
}
