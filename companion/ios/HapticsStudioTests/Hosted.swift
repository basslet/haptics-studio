/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI
import Testing

@testable import HapticsStudio

/// The suites that open windows, one test at a time: at the same time they hold up each other, and
/// every other test, on the main thread until their time is up.
@Suite(.serialized) enum Screens {}

/// Screens in a window of the test host, read as a screen reader reads them.
enum Hosted {
  struct Element {
    var id: String
    var label: String
    var value: String
    var traits: UIAccessibilityTraits
    var frame: CGRect
  }

  /// SwiftUI makes what a screen reader reads only while something asks for it.
  private static let automation: Void = {
    let root = ProcessInfo.processInfo.environment["IPHONE_SIMULATOR_ROOT"] ?? ""
    guard let library = dlopen(root + "/usr/lib/libAccessibility.dylib", RTLD_NOW),
      let symbol = dlsym(library, "_AXSSetAutomationEnabled")
    else { return }
    unsafeBitCast(symbol, to: (@convention(c) (Int32) -> Void).self)(1)
  }()

  static func window(_ size: CGSize, _ root: some View) throws -> UIWindow {
    let scene = try #require(UIApplication.shared.connectedScenes.first as? UIWindowScene)
    let window = UIWindow(windowScene: scene)
    window.frame = CGRect(origin: .zero, size: size)
    window.rootViewController = UIHostingController(rootView: root)
    window.isHidden = false
    return window
  }

  static func elements(_ node: NSObject) -> [Element] {
    _ = automation
    if node.isAccessibilityElement {
      let id = node.responds(to: Selector(("accessibilityIdentifier")))
      return [
        Element(
          id: id ? node.value(forKey: "accessibilityIdentifier") as? String ?? "" : "",
          label: node.accessibilityLabel ?? "", value: node.accessibilityValue ?? "",
          traits: node.accessibilityTraits, frame: node.accessibilityFrame)
      ]
    }
    let children =
      node.accessibilityElements as? [NSObject] ?? (node as? UIView)?.subviews ?? []
    return children.flatMap(elements)
  }

  /// What the window draws, one pixel a point.
  static func picture(_ window: UIWindow) throws -> CGImage {
    let format = UIGraphicsImageRendererFormat()
    format.scale = 1
    let picture = UIGraphicsImageRenderer(bounds: window.bounds, format: format).image { _ in
      window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
    }
    return try #require(picture.cgImage)
  }

  /// The colour at a point of a picture.
  static func pixel(_ picture: CGImage, at point: CGPoint) throws -> [UInt8] {
    let area = CGRect(x: point.x, y: point.y, width: 1, height: 1)
    let one = try #require(picture.cropping(to: area))
    var pixel = [UInt8](repeating: 0, count: 4)
    let context = try #require(
      CGContext(
        data: &pixel, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4,
        space: CGColorSpaceCreateDeviceRGB(),
        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
    context.draw(one, in: CGRect(x: 0, y: 0, width: 1, height: 1))
    return pixel
  }

  /// Where the fingers are taken: the play button, or the ring of Scroll.
  static func surfaces(in view: UIView) -> [CGRect] {
    if view is PressSurface.Surface { return [view.convert(view.bounds, to: nil)] }
    return view.subviews.flatMap(surfaces)
  }

  /// The limit counts looks, not seconds: on a slow machine the other suites can hold the main
  /// thread for longer than a minute.
  static func until(_ what: String, _ holds: () -> Bool) async throws {
    for _ in 0..<600 {
      if holds() { return }
      try await Task.sleep(for: .milliseconds(50))
    }
    try #require(Bool(false), "no \(what)")
  }

  /// What is on the screen once it no longer changes and holds `what`.
  static func settled(_ window: UIWindow, _ what: String) async throws -> [Element] {
    var last: [String] = []
    var still = 0
    var found: [Element] = []
    try await until(what) {
      found = elements(window)
      let now = found.map { "\($0.label) \($0.frame)" }
      still = now == last && found.contains { $0.label == what || $0.id == what } ? still + 1 : 0
      last = now
      return still == 4
    }
    return found
  }

  /// A picture under the state's name, where `SHOTS_DIR` names a folder.
  static func save(_ window: UIWindow, _ name: String) throws {
    guard let folder = ProcessInfo.processInfo.environment["SHOTS_DIR"] else { return }
    let picture = UIGraphicsImageRenderer(bounds: window.bounds).pngData { _ in
      window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
    }
    try picture.write(to: URL(filePath: folder).appending(path: "\(name).png"))
  }
}
