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

  private func settle() async throws {
    try await Task.sleep(for: .milliseconds(600))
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
  func unfoldedTheButtonStandsInTheRightHalf(_ size: CGSize) async throws {
    let window = try window(size, try demos())
    defer { window.isHidden = true }
    try await settle()
    let found = surfaces(in: window)
    let button = try #require(found.first)
    #expect(found.count == 1)
    #expect(button.minX >= size.width / 2 && button.maxX <= size.width)
    #expect(button.width >= 48 && button.maxY <= size.height)
    try save(window, "Fold-\(Int(size.width))")
  }

  @Test(arguments: [CGSize(width: 390, height: 844), CGSize(width: 466, height: 678)])
  func foldedThereIsNoListBesidePlay(_ size: CGSize) async throws {
    let window = try window(size, try demos())
    defer { window.isHidden = true }
    try await settle()
    let button = try #require(surfaces(in: window).first)
    // Not exactly in the middle where the system keeps room for a tab bar at the side.
    #expect(abs(button.midX - size.width / 2) <= 50)
    #expect(button.width >= 48 && button.maxY <= size.height)
    try save(window, "Folded-\(Int(size.width))")
  }

  @Test func unfoldedWithTheLargestText() async throws {
    let window = try window(CGSize(width: 951, height: 669), try demos())
    defer { window.isHidden = true }
    window.traitOverrides.preferredContentSizeCategory = .accessibilityExtraExtraExtraLarge
    try await settle()
    let button = try #require(surfaces(in: window).first)
    #expect(button.minX >= 951 / 2 && button.maxX <= 951 && button.width >= 48)
    try save(window, "Fold-LargeText")
  }

  @Test func foldingAndUnfoldingDoNotStopTheClip() async throws {
    let table = Table([clip("engine", ms: 30000)])
    let window = try window(CGSize(width: 466, height: 678), table.model)
    defer { window.isHidden = true }
    try await settle()
    table.press()
    table.release()
    _ = table.rig.take()
    for size in [CGSize(width: 951, height: 669), CGSize(width: 466, height: 678)] {
      window.frame.size = size
      try await settle()
      #expect(table.model.playing == .play)
    }
    #expect(table.rig.take() == [])
  }
}
