/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Network
import os

private let logger = Logger(
  subsystem: "io.github.basslet.hapticsstudio.companion", category: "Finder")

/// Looks for desktops on the network.
protocol Finder: AnyObject {
  var onFound: ((Computer) -> Void)? { get set }
  func start()
  func stop()
}

/// Hears the desktop's UDP broadcast. On an iPhone this needs an entitlement from Apple.
final class UDPFinder: Finder {
  var onFound: ((Computer) -> Void)?
  private let port: UInt16
  private var listener: NWListener?
  private var connections: [NWConnection] = []

  init(port: UInt16 = 9998) {
    self.port = port
  }

  /// What the desktop sends: `{"hostname": …, "port": …}`, from the address `host`.
  nonisolated static func computer(_ data: Data, from host: String) -> Computer? {
    struct Announcement: Decodable {
      let hostname: String
      let port: Int
    }
    guard data.count <= Limits.text,
      let announcement = try? JSONDecoder().decode(Announcement.self, from: data),
      !announcement.hostname.isEmpty, Address.isPort(announcement.port)
    else { return nil }
    // An IPv4 address comes with the interface it arrived on, "192.168.1.2%en0".
    let address = String(host.prefix { $0 != "%" })
    return Computer(name: announcement.hostname, host: address, port: announcement.port)
  }

  func start() {
    stop()
    let parameters = NWParameters.udp
    parameters.allowLocalEndpointReuse = true
    do {
      listener = try NWListener(using: parameters, on: NWEndpoint.Port(rawValue: port) ?? .any)
    } catch {
      logger.error("Cannot look for computers: \(error.localizedDescription)")
      return
    }
    // The listener and its connections run on the main queue.
    listener?.newConnectionHandler = { [weak self] connection in
      MainActor.assumeIsolated { self?.accept(connection) }
    }
    listener?.start(queue: .main)
  }

  func stop() {
    listener?.cancel()
    listener = nil
    for connection in connections { connection.cancel() }
    connections = []
  }

  private func accept(_ connection: NWConnection) {
    // Each sender is one connection; a flood of them drops the oldest.
    if connections.count >= Limits.computers { connections.removeFirst().cancel() }
    connections.append(connection)
    connection.start(queue: .main)
    receive(connection)
  }

  private func receive(_ connection: NWConnection) {
    connection.receiveMessage { [weak self] data, _, _, error in
      MainActor.assumeIsolated {
        guard let self, error == nil else { return }
        if let data, case .hostPort(let host, _) = connection.endpoint,
          let computer = Self.computer(data, from: "\(host)")
        {
          self.onFound?(computer)
        }
        self.receive(connection)
      }
    }
  }
}
