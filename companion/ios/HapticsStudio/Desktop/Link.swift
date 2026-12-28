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
  let manager: CheckedManager?
  private var socket: SocketIOClient? { manager?.defaultSocket }

  init(to computer: Computer, params: [String: String]) {
    manager = URL(string: "http://\(computer.host):\(computer.port)").map {
      CheckedManager(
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

/// The library ends the app on some damaged messages: it takes each attachment number and each
/// character for granted. Only what has the shape the desktop sends reaches it.
nonisolated final class CheckedManager: SocketManager, @unchecked Sendable {
  override func parseEngineMessage(_ msg: String) {
    if Self.isWhole(msg) { super.parseEngineMessage(msg) }
  }

  /// A connection, its end or an error, and events without namespace or acknowledgement.
  static func isWhole(_ message: String) -> Bool {
    let type = message.prefix(1)
    var rest = message.dropFirst()
    switch type {
    case "0", "4": return rest.first == "{" || rest.first == "\""
    case "1": return rest.isEmpty
    case "2": return event(rest, attachments: 0)
    case "5":
      let count = rest.prefix(while: \.isNumber)
      rest = rest.dropFirst(count.count)
      guard let count = Int(count), rest.first == "-" else { return false }
      return event(rest.dropFirst(), attachments: count)
    default: return false
    }
  }

  /// A list that starts with the event's name, whose placeholders point at attachments.
  private static func event(_ json: Substring, attachments: Int) -> Bool {
    guard json.first == "[",
      let list = try? JSONSerialization.jsonObject(with: Data(json.utf8)) as? [Any],
      list.first is String
    else { return false }
    return attachments == 0 || points(list, below: attachments)
  }

  private static func points(_ value: Any, below count: Int) -> Bool {
    if let list = value as? [Any] { return list.allSatisfy { points($0, below: count) } }
    guard let fields = value as? [String: Any] else { return true }
    // Read as the library reads them.
    if fields["_placeholder"] as? Bool == true {
      return (fields["num"] as? Int).map { (0..<count).contains($0) } ?? false
    }
    return fields.values.allSatisfy { points($0, below: count) }
  }
}
