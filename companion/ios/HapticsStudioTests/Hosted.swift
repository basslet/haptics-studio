/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI
import Testing

@testable import HapticsStudio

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

  /// The limit is generous, for a slow machine.
  static func until(_ what: String, _ holds: () -> Bool) async throws {
    let end = ContinuousClock.now + .seconds(60)
    while !holds() {
      try #require(ContinuousClock.now < end, "no \(what)")
      try await Task.sleep(for: .milliseconds(50))
    }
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

  /// A picture under the mockup's name, where `SHOTS_DIR` names a folder.
  static func save(_ window: UIWindow, _ name: String) throws {
    guard let folder = ProcessInfo.processInfo.environment["SHOTS_DIR"] else { return }
    let picture = UIGraphicsImageRenderer(bounds: window.bounds).pngData { _ in
      window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
    }
    try picture.write(to: URL(filePath: folder).appending(path: "\(name).png"))
  }
}
