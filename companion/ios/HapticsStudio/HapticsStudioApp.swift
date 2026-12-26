/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI
import os

private let logger = Logger(subsystem: "io.github.basslet.hapticsstudio.companion", category: "App")

@main
struct HapticsStudioApp: App {
  @UIApplicationDelegateAdaptor(Orientation.self) private var orientation
  @State private var model: PlayModel? = Self.makeModel()

  var body: some Scene {
    WindowGroup {
      if let model { AppShell(model: model) }
    }
  }

  private static func makeModel() -> PlayModel? {
    #if DEBUG
      // The unit tests bring their own motor and sound; a second audio engine gets in their way.
      if NSClassFromString("XCTestCase") != nil { return nil }
    #endif
    var demos: [RenderedClip] = []
    do { demos = try ClipLibrary().demos } catch {
      logger.error("The demos cannot be read: \(error.localizedDescription)")
    }
    let model = PlayModel(
      player: Player(motor: HapticMotor(), sound: EngineSound()), phones: SimplerPhones(),
      sections: [ClipSection(title: nil, clips: demos)])
    #if DEBUG
      DebugLaunch.apply(to: model)
    #endif
    return model
  }
}

/// Upright on every phone but an unfolded one.
final class Orientation: NSObject, UIApplicationDelegate {
  func application(
    _ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?
  ) -> UIInterfaceOrientationMask {
    let size = window?.screen.bounds.size ?? .zero
    return min(size.width, size.height) >= Constants.unfoldedSide ? .all : .portrait
  }
}
