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
  /// Made once, for the life of the app.
  @State private var parts: Parts? = Parts.make()

  var body: some Scene {
    WindowGroup {
      if let parts {
        #if DEBUG
          if HapticTestScreen.isAskedFor {
            HapticTestScreen(model: parts.model)
          } else {
            RootScreen(model: parts.model, pairing: parts.pairing, welcome: parts.welcome)
          }
        #else
          RootScreen(model: parts.model, pairing: parts.pairing, welcome: parts.welcome)
        #endif
      }
    }
  }
}

/// What the screens show and the one connection to the desktop.
struct Parts {
  let model: PlayModel
  let pairing: Pairing
  let welcome: Welcome

  static func make() -> Parts? {
    #if DEBUG
      // The unit tests bring their own motor and sound; a second audio engine gets in their way.
      if NSClassFromString("XCTestCase") != nil { return nil }
      DebugLaunch.reset()
    #endif
    var demos: [RenderedClip] = []
    var lessons: [RenderedClip] = []
    do {
      let library = try ClipLibrary()
      (demos, lessons) = (library.demos, library.lessons)
    } catch {
      logger.error("The clips cannot be read: \(error.localizedDescription)")
    }
    let model = PlayModel(
      player: Player(motor: HapticMotor(), sound: EngineSound()), phones: SimplerPhones(),
      sections: [ClipSection(title: nil, clips: demos)])
    // A lesson may play a demo too.
    model.library = demos + lessons
    var desktop: Desktop?
    #if DEBUG
      desktop = DebugDesktop.desktop(demos: demos)
    #endif
    let pairing = Pairing(desktop: desktop ?? .live(), model: model)
    pairing.watch()
    // A paired phone connects by itself; any other touches no network until Connect.
    pairing.desktop.resume()
    #if DEBUG
      DebugDesktop.pair(pairing.desktop)
      // So that a launch argument finds the project's clips.
      pairing.apply()
      DebugLaunch.apply(to: model)
    #endif
    return Parts(model: model, pairing: pairing, welcome: Welcome())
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
