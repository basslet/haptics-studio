/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI
import Testing

@testable import HapticsStudio

/// The real shell in a window of a given size: no simulator unfolds from the command line.
struct FoldTests {
  private func window(_ size: CGSize, _ model: PlayModel) throws -> UIWindow {
    let scene = try #require(UIApplication.shared.connectedScenes.first as? UIWindowScene)
    let window = UIWindow(windowScene: scene)
    window.frame = CGRect(origin: .zero, size: size)
    window.rootViewController = UIHostingController(rootView: AppShell(model: model))
    window.isHidden = false
    return window
  }

  /// Where the fingers are taken: the play button, or the ring of Scroll.
  private func surfaces(in view: UIView) -> [CGRect] {
    if view is PressSurface.Surface { return [view.convert(view.bounds, to: nil)] }
    return view.subviews.flatMap(surfaces)
  }

  /// Waits until the one surface stands where `fits` wants it and no longer moves. The limit
  /// is generous, for a slow machine.
  @discardableResult
  private func shown(_ window: UIWindow, _ fits: (CGRect) -> Bool = { _ in true }) async throws
    -> CGRect
  {
    var last = CGRect.null
    var still = 0
    try await until("the play button in \(window.frame.size)") {
      let found = surfaces(in: window)
      still = found.count == 1 && fits(found[0]) && found[0] == last ? still + 1 : 0
      last = found.first ?? .null
      return still == 3
    }
    return last
  }

  private func until(_ what: String, _ holds: () -> Bool) async throws {
    let end = ContinuousClock.now + .seconds(60)
    while !holds() {
      try #require(ContinuousClock.now < end, "no \(what)")
      try await Task.sleep(for: .milliseconds(50))
    }
  }

  /// SwiftUI makes what a screen reader reads only while something asks for it.
  private static let automation: Void = {
    let root = ProcessInfo.processInfo.environment["IPHONE_SIMULATOR_ROOT"] ?? ""
    guard let library = dlopen(root + "/usr/lib/libAccessibility.dylib", RTLD_NOW),
      let symbol = dlsym(library, "_AXSSetAutomationEnabled")
    else { return }
    unsafeBitCast(symbol, to: (@convention(c) (Int32) -> Void).self)(1)
  }()

  private struct Element {
    var id: String
    var label: String
    var traits: UIAccessibilityTraits
    var frame: CGRect
  }

  private func elements(_ node: NSObject) -> [Element] {
    _ = Self.automation
    if node.isAccessibilityElement {
      let id = node.responds(to: Selector(("accessibilityIdentifier")))
      return [
        Element(
          id: id ? node.value(forKey: "accessibilityIdentifier") as? String ?? "" : "",
          label: node.accessibilityLabel ?? "", traits: node.accessibilityTraits,
          frame: node.accessibilityFrame)
      ]
    }
    let children =
      node.accessibilityElements as? [NSObject] ?? (node as? UIView)?.subviews ?? []
    return children.flatMap(elements)
  }

  /// A picture under the mockup's name, where `SHOTS_DIR` names a folder.
  private func save(_ window: UIWindow, _ name: String) throws {
    guard let folder = ProcessInfo.processInfo.environment["SHOTS_DIR"] else { return }
    let picture = UIGraphicsImageRenderer(bounds: window.bounds).pngData { _ in
      window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
    }
    try picture.write(to: URL(filePath: folder).appending(path: "\(name).png"))
  }

  private func demos() throws -> PlayModel {
    let table = Table(try ClipLibrary().demos)
    table.model.open("gear")
    table.model.mode = .loop
    return table.model
  }

  @Test(arguments: [CGSize(width: 951, height: 669), CGSize(width: 841, height: 701)])
  func unfoldedTheListAndPlayStandInTheirHalves(_ size: CGSize) async throws {
    let window = try window(size, try demos())
    defer { window.isHidden = true }
    let button = try await shown(window) { $0.minX >= size.width / 2 }
    #expect(button.width >= 48 && button.maxX <= size.width && button.maxY <= size.height)
    let all = elements(window)
    let rows = all.filter { $0.id.hasPrefix("row.") }
    #expect(rows.count > 3)
    for row in rows {
      #expect(row.frame.minX >= 0 && row.frame.maxX <= size.width / 2, "\(row.label)")
      #expect(row.frame.height >= 48)
    }
    let right = ["connect", "clipName", "length", "play.play", "simpler"]
    let modes = ["One-shot", "Hold", "Loop", "Scroll"]
    let column = all.filter { right.contains($0.id) || modes.contains($0.label) }
    #expect(column.count == right.count + modes.count)
    for (index, one) in column.enumerated() {
      // Beside the list and centred in the right half. A tab bar at the side, which a folded
      // iPhone Duo keeps in this window, moves the line between them off the middle.
      #expect(rows.allSatisfy { $0.frame.maxX <= one.frame.minX }, "\(one.label)")
      #expect(one.frame.midX > size.width / 2 && one.frame.maxX <= size.width, "\(one.label)")
      #expect(one.frame.maxY <= size.height, "\(one.label)")
      if one.id != "length" { #expect(one.frame.height >= 47.5, "\(one.label)") }
      for other in column.dropFirst(index + 1) {
        let both = one.frame.intersection(other.frame)
        #expect(both.isNull || both.width < 1 || both.height < 1, "\(one.label), \(other.label)")
      }
    }
    try save(window, "Fold-\(Int(size.width))")
  }

  @Test(arguments: [CGSize(width: 390, height: 844), CGSize(width: 466, height: 678)])
  func foldedThereIsNoListBesidePlay(_ size: CGSize) async throws {
    let window = try window(size, try demos())
    defer { window.isHidden = true }
    // Not exactly in the middle where the system keeps room for a tab bar at the side.
    let button = try await shown(window) { abs($0.midX - size.width / 2) <= 50 }
    #expect(button.width >= 48 && button.maxY <= size.height)
    let all = elements(window)
    #expect(!all.contains { $0.id.hasPrefix("row.") })
    #expect(all.first { $0.id == "clipName" }?.traits.contains(.button) == true)
    try save(window, "Folded-\(Int(size.width))")
  }

  @Test func besideTheListTheNameIsAHeadingAndNoButton() async throws {
    let window = try window(CGSize(width: 951, height: 669), try demos())
    defer { window.isHidden = true }
    try await shown(window) { $0.minX >= 951 / 2 }
    let name = try #require(elements(window).first { $0.id == "clipName" })
    #expect(name.traits.contains(.header) && !name.traits.contains(.button))
  }

  @Test func unfoldingClosesTheClipPanel() async throws {
    let model = try demos()
    let window = try window(CGSize(width: 466, height: 678), model)
    defer { window.isHidden = true }
    try await shown(window)
    model.panel = .clips
    try await until("the panel") { elements(window).contains { $0.id == "row.gear" } }
    window.frame.size = CGSize(width: 951, height: 669)
    try await until("the panel closing") { model.panel == nil }
  }

  @Test func aProjectsNameIsShownAsItIsWritten() async throws {
    let table = Table([clip("a", ms: 100)])
    table.model.show(table.model.sections, open: "a", project: "Kick *v2*")
    let scene = try #require(UIApplication.shared.connectedScenes.first as? UIWindowScene)
    let window = UIWindow(windowScene: scene)
    window.rootViewController = UIHostingController(
      rootView: ClipList(model: table.model, done: {}))
    window.isHidden = false
    defer { window.isHidden = true }
    try await until("the title") { elements(window).contains { $0.traits.contains(.header) } }
    let titles = elements(window).filter { $0.traits.contains(.header) }.map(\.label)
    #expect(titles == ["Kick *v2*"])
  }

  /// Whether the white of the button reaches its edge, so that it is drawn at its full size.
  private func reachesItsEdge(_ window: UIWindow, _ button: CGRect) throws -> Bool {
    let format = UIGraphicsImageRendererFormat()
    format.scale = 1
    let picture = UIGraphicsImageRenderer(bounds: window.bounds, format: format).image { _ in
      window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
    }
    let edge = try #require(
      picture.cgImage?.cropping(
        to: CGRect(x: Int(button.minX.rounded(.up)) + 1, y: Int(button.midY), width: 1, height: 1)))
    var pixel = [UInt8](repeating: 0, count: 4)
    let context = try #require(
      CGContext(
        data: &pixel, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4,
        space: CGColorSpaceCreateDeviceRGB(),
        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
    context.draw(edge, in: CGRect(x: 0, y: 0, width: 1, height: 1))
    return pixel[0] > 200
  }

  @Test(arguments: [true, false])
  func reduceMotionKeepsThePlayingButtonAtItsSize(_ reduced: Bool) async throws {
    let table = Table([clip("engine", ms: 30000)])
    let window = try window(CGSize(width: 390, height: 844), table.model)
    defer { window.isHidden = true }
    window.rootViewController = UIHostingController(
      rootView: AppShell(model: table.model).environment(\._accessibilityReduceMotion, reduced))
    let button = try await shown(window)
    table.press()
    table.release()
    try await until("the playing button") {
      elements(window).contains { $0.id == "play.play" && $0.label == "Stop" }
    }
    #expect(try reachesItsEdge(window, button) == reduced)
  }

  @Test func unfoldedWithTheLargestText() async throws {
    let window = try window(CGSize(width: 951, height: 669), try demos())
    defer { window.isHidden = true }
    window.traitOverrides.preferredContentSizeCategory = .accessibilityExtraExtraExtraLarge
    let button = try await shown(window) { $0.minX >= 951 / 2 }
    #expect(button.maxX <= 951 && button.width >= 48)
    try save(window, "Fold-LargeText")
  }

  @Test func foldingAndUnfoldingDoNotStopTheClip() async throws {
    let table = Table([clip("engine", ms: 30000)])
    let window = try window(CGSize(width: 466, height: 678), table.model)
    defer { window.isHidden = true }
    try await shown(window)
    table.press()
    table.release()
    _ = table.rig.take()
    window.frame.size = CGSize(width: 951, height: 669)
    try await shown(window) { $0.minX >= 951 / 2 }
    #expect(table.model.playing == .play)
    window.frame.size = CGSize(width: 466, height: 678)
    try await shown(window) { $0.maxX <= 466 }
    #expect(table.model.playing == .play)
    // The screen built anew over the same model, as the system may do.
    window.rootViewController = UIHostingController(rootView: AppShell(model: table.model))
    try await shown(window)
    #expect(table.model.playing == .play)
    #expect(table.rig.take() == [])
  }
}
