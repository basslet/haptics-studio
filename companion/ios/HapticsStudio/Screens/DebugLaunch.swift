/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

#if DEBUG
  import Foundation

  /// Launch arguments of debug builds, so that a test reaches a state and a picture of it is
  /// the same every time. `UserDefaults` reads `-name value` from the arguments.
  enum DebugLaunch {
    /// `-reset YES` starts as a phone that never ran the app: a simulator keeps what earlier
    /// tests set.
    static func reset(_ defaults: UserDefaults = .standard) {
      guard defaults.bool(forKey: "reset"), let id = Bundle.main.bundleIdentifier else { return }
      defaults.removePersistentDomain(forName: id)
    }

    static func apply(to model: PlayModel, _ arguments: UserDefaults = .standard) {
      // A test's motor: a simulator has none, and its volume is the Mac's.
      if arguments.bool(forKey: "uiTest") {
        model.hasHaptics = !arguments.bool(forKey: "noHaptics")
        model.forcedVolumeZero = arguments.bool(forKey: "volumeOff")
      }
      if arguments.bool(forKey: "testClips") {
        model.show(
          [ClipSection(title: nil, clips: model.clips + testClips(model.clips.first))],
          open: model.openID)
      }
      if let id = arguments.string(forKey: "clip") { model.open(id) }
      if let mode = arguments.string(forKey: "mode").flatMap(PlayMode.init) { model.mode = mode }
      if arguments.object(forKey: "elapsedMs") != nil {
        model.stop(
          at: arguments.double(forKey: "elapsedMs"), halted: arguments.bool(forKey: "halt"))
      }
      if arguments.object(forKey: "gripDeg") != nil {
        model.turned(
          to: arguments.double(forKey: "gripDeg"), gapMs: arguments.integer(forKey: "gapMs"))
      }
    }

    /// Lengths the demos do not have: none, 50 ms and 30 s.
    static func testClips(_ demo: RenderedClip?) -> [RenderedClip] {
      [("empty", "new_clip", 0), ("toggle", "toggle", 50), ("engine", "engine_run", 30000)].map {
        id, name, ms in
        var clip = RenderedClip(
          id: id, name: name,
          shape: Shape(lengthMs: ms, amplitude: [], frequency: [], emphasis: []))
        guard ms > 0 else { return clip }
        let points = (0...100).map { Double($0) / 100 }
        clip.shape.amplitude = points.map {
          Shape.Point(ms: $0 * Double(ms), value: 0.3 + 0.6 * abs(sin($0 * 23)) * abs(cos($0 * 7)))
        }
        clip.shape.frequency = points.map {
          Shape.Point(ms: $0 * Double(ms), value: 0.5 + 0.5 * sin($0 * 9))
        }
        clip.shape.emphasis = [0.02, 0.3, 0.55, 0.8].map {
          Shape.Emphasis(ms: $0 * Double(ms), amplitude: 1, frequency: 0.5)
        }
        clip.ahap = demo?.ahap
        clip.withoutEmphasis = demo?.withoutEmphasis
        clip.sound = demo?.sound
        return clip
      }
    }
  }
#endif
