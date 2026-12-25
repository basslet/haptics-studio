/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import SocketIO

enum LinkEvent {
  case message(String, Any?)
  /// The connection could not be made or is gone.
  case closed
}

/// One connection to the desktop. It does not try again by itself.
protocol Link: AnyObject {
  var onEvent: ((LinkEvent) -> Void)? { get set }
  func open()
  func close()
  func send(_ event: String, _ fields: [String: Any]?)
}

/// `Link` over Socket.IO, which calls back on the main queue.
final class SocketLink: Link {
  var onEvent: ((LinkEvent) -> Void)?
  private let manager: SocketManager?
  private var socket: SocketIOClient? { manager?.defaultSocket }

  init(to computer: Computer, params: [String: String]) {
    manager = URL(string: "http://\(computer.host):\(computer.port)").map {
      SocketManager(
        socketURL: $0,
        config: [
          .log(false), .version(.three), .path("/ws"), .reconnects(false),
          // The library's WebSocket slows down quadratically with the size of a message: a
          // long sound outlasts the ping timeout and drops the connection.
          .forcePolling(true),
          .connectParams(params),
        ])
    }
  }

  func open() {
    guard let socket else {
      onEvent?(.closed)
      return
    }
    socket.onAny { [weak self] event in
      self?.onEvent?(.message(event.event, event.items?.first))
    }
    for gone in [SocketClientEvent.error, .disconnect] {
      socket.on(clientEvent: gone) { [weak self] _, _ in self?.onEvent?(.closed) }
    }
    socket.connect()
  }

  func close() {
    socket?.removeAllHandlers()
    manager?.disconnect()
  }

  func send(_ event: String, _ fields: [String: Any]?) {
    if let fields {
      socket?.emit(event, fields)
    } else {
      socket?.emit(event)
    }
  }
}
