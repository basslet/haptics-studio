/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI
import Testing

@testable import HapticsStudio

private let size = CGSize(width: 390, height: 844)

/// The panel, the code screen and the play button, as they are drawn.
@Suite(.serialized)
struct PanelTests {
  /// A paired phone in a state in which the app would try by itself.
  enum Waiting: CaseIterable { case refused, codeAsked, codeWrong, unreachable, away }

  private func phone(_ state: Waiting) -> Paired {
    let phone = Paired()
    phone.connect(["a"])
    switch state {
    case .refused:
      phone.desk.isRefused = true
      phone.lose()
    case .codeAsked, .codeWrong:
      phone.lose()
      phone.desktop.wake()
      phone.emit("auth_required")
      if state == .codeWrong { phone.emit("auth_request", ["status": "error"]) }
    case .unreachable:
      phone.desktop.connect(to: Computer(name: "other", host: "other", port: 9999))
      phone.desk.close()
    case .away:
      phone.desktop.disconnect()
      phone.desktop.connect(to: DesktopRig.computer)
      phone.desk.close()
    }
    phone.model.panel = .connect
    phone.pairing.apply()
    return phone
  }

  @Test(arguments: Waiting.allCases)
  func disconnectIsOfferedWhereverTheAppWouldTryByItself(_ state: Waiting) async throws {
    let phone = phone(state)
    let window = try Hosted.window(size, AppShell(model: phone.model, pairing: phone.pairing))
    defer { window.isHidden = true }
    let elements = try await Hosted.settled(window, "Disconnect")
    if state == .away {
      let status = elements.first { $0.id == "status" }?.label
      #expect(status == "No answer. Is Haptics Studio open on the computer?")
      #expect(elements.contains { $0.label == "Connect to another computer" })
    }
  }

  /// The row where the panel ends, at the screen's left edge, or 0 while nothing of it shows.
  private func edge(_ window: UIWindow, below: CGFloat) throws -> CGFloat {
    let picture = try Hosted.picture(window)
    let scrim = try Hosted.pixel(picture, at: CGPoint(x: 2, y: below))
    for y in stride(from: below, to: 80, by: -4) {
      let colour = try Hosted.pixel(picture, at: CGPoint(x: 2, y: y))
      if zip(colour, scrim).contains(where: { abs(Int($0) - Int($1)) > 6 }) { return y }
    }
    return 0
  }

  /// Every place the panel's end is seen at while it opens, and where it stays.
  private func opening(_ window: UIWindow, _ model: PlayModel) async throws
    -> (seen: [CGFloat], final: CGFloat)
  {
    model.panel = .connect
    var seen: [CGFloat] = []
    let end = ContinuousClock.now + .seconds(1.5)
    while ContinuousClock.now < end {
      seen.append(try edge(window, below: 700))
      try await Task.sleep(for: .milliseconds(5))
    }
    let final = try edge(window, below: 700)
    model.panel = nil
    try await Hosted.until("the panel closing") { (try? edge(window, below: 700)) == 0 }
    return (seen.filter { $0 > 0 }, final)
  }

  @Test(arguments: [true, false])
  func reduceMotionFadesThePanelInPlace(_ reduced: Bool) async throws {
    let phone = Paired()
    phone.connect(["a"])
    let window = try Hosted.window(
      size,
      AppShell(model: phone.model, pairing: phone.pairing)
        .environment(\._accessibilityReduceMotion, reduced))
    defer { window.isHidden = true }
    _ = try await Hosted.settled(window, "play.play")
    var moved = false
    // A busy machine can miss every frame between the first and the last.
    for _ in 0..<5 where !moved {
      let (seen, final) = try await opening(window, phone.model)
      #expect(final > 100)
      moved = seen.contains { $0 < final - 12 }
    }
    #expect(moved != reduced)
  }

  @Test(arguments: ["new_clip", "toggle"])
  func theButtonIsWhiteOnlyWithHapticsToPlay(_ id: String) async throws {
    let table = Table(DebugLaunch.testClips(nil))
    table.model.open(id)
    let desktop = DesktopRig().desktop
    let pairing = Pairing(desktop: desktop, model: table.model, announce: { _ in })
    let window = try Hosted.window(size, AppShell(model: table.model, pairing: pairing))
    defer { window.isHidden = true }
    _ = try await Hosted.settled(window, "play.play")
    let button = try #require(Hosted.surfaces(in: window).first)
    let inside = CGPoint(x: button.minX + 8, y: button.midY)
    let colour = try Hosted.pixel(try Hosted.picture(window), at: inside)
    #expect((colour[0] > 200) == (id == "toggle"))
  }

  @Test(arguments: ["123", "1234"])
  func theCodeIsSentOnlyWithAllFourDigits(_ code: String) async throws {
    let phone = Paired()
    let flow = phone.pairing.connect
    flow.begin()
    flow.proceed()
    flow.connect(to: DesktopRig.computer)
    phone.desk.emit("auth_required")
    flow.code = code
    let window = try Hosted.window(size, ConnectScreens(connect: flow, close: {}))
    defer { window.isHidden = true }
    let elements = try await Hosted.settled(window, "Connect")
    let button = try #require(
      elements.first { $0.label == "Connect" && $0.traits.contains(.button) })
    #expect(button.traits.contains(.notEnabled) == (code.count < 4))
  }
}
