/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import AVFoundation
import UIKit
import os

private let logger = Logger(
  subsystem: "io.github.basslet.hapticsstudio.companion", category: "EngineSound")

/// The loudspeaker, over `AVAudioEngine`. It plays in silent mode too.
final class EngineSound: Sound {
  var onInterrupted: (() -> Void)?
  var onVolumeChange: (() -> Void)?
  var isVolumeZero: Bool { session.outputVolume == 0 }

  private(set) var engine: AVAudioEngine
  private let makeEngine: () -> AVAudioEngine
  private let session = AVAudioSession.sharedInstance()
  private var volume: NSKeyValueObservation?
  private var observers: [any NSObjectProtocol] = []
  /// The nodes on the engine, so that the node of a voice that is gone can be taken off.
  private var nodes: [(voice: Weak, node: AVAudioPlayerNode)] = []

  private struct Weak { weak var voice: EngineVoice? }

  init(makeEngine: @escaping () -> AVAudioEngine = { AVAudioEngine() }) {
    self.makeEngine = makeEngine
    engine = makeEngine()
    observe()
    _ = start()
  }

  func prepare(_ url: URL, trimAt: Double?) -> (any SoundVoice)? {
    do {
      let voice = try EngineVoice(owner: self, url: url, trimAt: trimAt)
      attach(voice)
      return voice
    } catch {
      logger.error("A sound cannot be read: \(error.localizedDescription)")
      return nil
    }
  }

  /// `false` when the system does not let the app play now, as during a call.
  func start() -> Bool {
    // Activating the session blocks, and a running engine needs none of this.
    if engine.isRunning { return true }
    do {
      // Here, not once: a reset of the system's audio also resets the category.
      try session.setCategory(.playback, options: .mixWithOthers)
      // A stop and a start take effect at the next block of sound. In the usual 21 ms, hits of a
      // fast Scroll cancel each other. Only a wish: without it there is still sound.
      try? session.setPreferredIOBufferDuration(0.005)
      try session.setActive(true)
      // The engine needs its mixer before it starts.
      _ = engine.mainMixerNode
      try engine.start()
      return true
    } catch {
      logger.error("No sound: \(error.localizedDescription)")
      return false
    }
  }

  func attach(_ voice: EngineVoice) {
    for gone in nodes where gone.voice.voice == nil { engine.detach(gone.node) }
    nodes.removeAll { $0.voice.voice == nil }
    guard voice.node.engine !== engine else { return }
    // A node of an engine that was reset cannot move to the next one.
    voice.node = AVAudioPlayerNode()
    engine.attach(voice.node)
    engine.connect(voice.node, to: engine.mainMixerNode, format: voice.format)
    nodes.append((Weak(voice: voice), voice.node))
  }

  private func reset() {
    nodes = []
    engine = makeEngine()
    onInterrupted?()
    _ = start()
  }

  private func observe() {
    // The system reports the volume off the main thread.
    volume = session.observe(\.outputVolume) { @Sendable [weak self] _, _ in
      Task { @MainActor in self?.onVolumeChange?() }
    }
    on(AVAudioSession.interruptionNotification, key: AVAudioSessionInterruptionTypeKey) {
      sound, value in
      if value == AVAudioSession.InterruptionType.began.rawValue {
        sound.onInterrupted?()
        // So that the next start activates the session again.
        sound.engine.stop()
      } else {
        _ = sound.start()
      }
    }
    on(AVAudioSession.routeChangeNotification, key: AVAudioSessionRouteChangeReasonKey) {
      sound, value in
      if value == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue {
        sound.onInterrupted?()
      }
    }
    // The engine has stopped itself: a running sound is gone.
    on(.AVAudioEngineConfigurationChange) { sound, _ in
      // A running engine is not the one that changed: the report is from one before a reset.
      guard !sound.engine.isRunning else { return }
      sound.onInterrupted?()
      _ = sound.start()
    }
    on(AVAudioSession.mediaServicesWereResetNotification) { sound, _ in sound.reset() }
    on(UIApplication.didBecomeActiveNotification) { sound, _ in _ = sound.start() }
  }

  /// Calls `action` on the main thread with the number the notification holds under `key`.
  private func on(
    _ name: Notification.Name, key: String? = nil,
    _ action: @escaping @MainActor @Sendable (EngineSound, UInt?) -> Void
  ) {
    let observer = NotificationCenter.default.addObserver(forName: name, object: nil, queue: .main)
    {
      @Sendable [weak self] notification in
      let value = key.flatMap { notification.userInfo?[$0] as? UInt }
      MainActor.assumeIsolated {
        if let self { action(self, value) }
      }
    }
    observers.append(observer)
  }
}
