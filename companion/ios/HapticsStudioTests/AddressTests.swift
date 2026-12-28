/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Network
import Testing

@testable import HapticsStudio

struct AddressTests {
  @Test(arguments: [
    ("192.168.1.20", "192.168.1.20", 9999), (" 10.0.0.1:19120 ", "10.0.0.1", 19120),
    ("studio", "studio", 9999), ("My-Mac.local", "My-Mac.local", 9999),
    ("my_pc.local.:80", "my_pc.local.", 80),
  ])
  func takes(text: String, host: String, port: Int) throws {
    let computer = try Address.parse(text, defaultPort: 9999)
    #expect(computer == Computer(name: host, host: host, port: port))
  }

  @Test(arguments: [
    ("", AddressError.empty), (":80", .empty), ("studio:0", .port), ("studio:70000", .port),
    ("studio:x", .port), ("300.1.1.1", .ipv4), ("1.2.3", .ipv4), ("12345", .ipv4),
    ("http://studio", .form), ("fe80::1", .form), ("my mac", .form), ("-a", .form),
    ("a..local", .form), ("studio/path", .form), ("user@studio", .form), ("studio.", .form),
    ("example.com", .domain), ("mac.lan", .domain),
  ])
  func rejectsWithAReason(text: String, reason: AddressError) {
    #expect(throws: reason) { try Address.parse(text, defaultPort: 9999) }
  }

  @Test func theLaunchArgumentNamesThePort() throws {
    let defaults = try #require(UserDefaults(suiteName: UUID().uuidString))
    #expect(Address.defaultPort(defaults) == 9999)
    // `-desktopPort 19120` arrives as a string.
    defaults.set("19120", forKey: "desktopPort")
    #expect(Address.defaultPort(defaults) == 19120)
    defaults.set("no", forKey: "desktopPort")
    #expect(Address.defaultPort(defaults) == 9999)
  }

  @Test func plainConnectionsAreAllowedOnTheLocalNetworkOnly() throws {
    let security = try #require(
      Bundle.main.object(forInfoDictionaryKey: "NSAppTransportSecurity") as? [String: Any])
    #expect(security as NSDictionary == ["NSAllowsLocalNetworking": true] as NSDictionary)
    #expect(Bundle.main.object(forInfoDictionaryKey: "NSLocalNetworkUsageDescription") != nil)
  }

  @Test func readsTheDesktopsAnnouncement() {
    let data = Data(#"{"hostname":"studio.local","port":9999}"#.utf8)
    #expect(
      UDPFinder.computer(data, from: "192.168.1.2%en0")
        == Computer(name: "studio.local", host: "192.168.1.2", port: 9999))
    for wrong in ["", "[]", #"{"hostname":"","port":1}"#, #"{"hostname":"a","port":0}"#] {
      #expect(UDPFinder.computer(Data(wrong.utf8), from: "h") == nil)
    }
  }

  @Test func hearsAnAnnouncement() async throws {
    let finder = UDPFinder(port: 19129)
    var found: Computer?
    finder.onFound = { found = $0 }
    finder.start()
    defer { finder.stop() }
    let sender = NWConnection(host: "127.0.0.1", port: 19129, using: .udp)
    sender.start(queue: .main)
    defer { sender.cancel() }
    for _ in 0..<100 where found == nil {
      sender.send(
        content: Data(#"{"hostname":"studio","port":19120}"#.utf8), completion: .idempotent)
      try await Task.sleep(for: .milliseconds(50))
    }
    #expect(found == Computer(name: "studio", host: "127.0.0.1", port: 19120))
  }
}
