/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import AVFoundation

/// How a hit starts its sound.
enum Way: String, CaseIterable {
  case restarted = "Stopped, started"
  case next = "Never stopped, next block"
  case exact = "Never stopped, exact time"
}

/// The block of sound the app asks the system for. The system may give another length, so the log
/// shows what `ioBufferDuration` really is.
enum Block: String, CaseIterable {
  case usual = "21 ms"
  case small = "5 ms"

  var seconds: Double { self == .small ? 0.005 : 1024.0 / 48000 }
}

/// The loudspeaker: one player node on an `AVAudioEngine`, a click made of computed samples, and a
/// recording of the app's own mix.
final class Speaker {
  private let engine = AVAudioEngine()
  private let node = AVAudioPlayerNode()
  private var buffer: AVAudioPCMBuffer?
  private var recording: Recording?

  init() { engine.attach(node) }

  /// Sets the block, starts the engine and makes the clip's sound. Takes a second.
  func prepare(_ clip: Clip, block: Block) async -> Bool {
    do {
      let session = AVAudioSession.sharedInstance()
      try session.setCategory(.playback, options: .mixWithOthers)
      try session.setPreferredIOBufferDuration(block.seconds)
      try session.setActive(true)
      // The system takes a moment to change the block.
      try? await Task.sleep(for: .seconds(1))
      if Task.isCancelled { return false }
      guard
        let format = AVAudioFormat(standardFormatWithSampleRate: session.sampleRate, channels: 1)
      else { return false }
      engine.connect(node, to: engine.mainMixerNode, format: format)
      buffer = Self.sound(clip, format)
      try engine.start()
      return buffer != nil
    } catch {
      log("no sound: \(error.localizedDescription)")
      return false
    }
  }

  /// Silence as long as the clip, with a click at each onset: 8 ms of a 2 kHz tone that dies away.
  private static func sound(_ clip: Clip, _ format: AVAudioFormat) -> AVAudioPCMBuffer? {
    let rate = format.sampleRate
    let frames = AVAudioFrameCount(clip.seconds * rate)
    guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frames),
      let samples = buffer.floatChannelData?[0]
    else { return nil }
    buffer.frameLength = frames
    for i in 0..<Int(frames) { samples[i] = 0 }
    for onset in clip.onsets {
      let first = Int(onset.seconds * rate)
      for i in 0..<Int(0.008 * rate) where first + i < Int(frames) {
        let t = Double(i) / rate
        samples[first + i] = 0.8 * onset.strength * Float(sin(2 * .pi * 2000 * t) * exp(-t / 0.002))
      }
    }
    return buffer
  }

  /// For the ways that never stop the player.
  func startPlayer() { node.play() }

  /// One hit of the sound, `false` if there is none. An exact time lies `lead` ahead.
  func hit(_ way: Way, lead: Double) -> Bool {
    // The system stops the engine when the output changes, and in a call.
    guard let buffer, engine.isRunning else {
      log("no sound: the engine has stopped")
      return false
    }
    switch way {
    case .restarted:
      node.stop()
      node.scheduleBuffer(buffer, at: nil)
      node.play()
    case .next:
      node.scheduleBuffer(buffer, at: nil, options: .interrupts)
    case .exact:
      let time = AVAudioTime(
        hostTime: mach_absolute_time() + AVAudioTime.hostTime(forSeconds: lead))
      node.scheduleBuffer(buffer, at: time, options: .interrupts)
    }
    return true
  }

  /// `blocks` of sound and 5 ms. One block is what the runs of 20 hits try, and with the 21 ms
  /// block hits come too late with it; two blocks are on time.
  func lead(blocks: Double) -> Double {
    blocks * AVAudioSession.sharedInstance().ioBufferDuration + 0.005
  }

  /// Records the main mixer to a WAV file in Documents until `stop`.
  func record(_ name: String) {
    let format = engine.mainMixerNode.outputFormat(forBus: 0)
    let settings: [String: Any] = [
      AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: format.sampleRate,
      AVNumberOfChannelsKey: format.channelCount, AVLinearPCMBitDepthKey: 16,
      AVLinearPCMIsFloatKey: false,
    ]
    let url = URL.documentsDirectory.appending(path: "\(name).wav")
    do {
      let file = try AVAudioFile(forWriting: url, settings: settings)
      let recording = Recording(file)
      self.recording = recording
      engine.mainMixerNode.installTap(onBus: 0, bufferSize: 1024, format: format) {
        @Sendable buffer, _ in recording.write(buffer)
      }
    } catch {
      log("no recording: \(error.localizedDescription)")
    }
  }

  func stop() {
    node.stop()
    engine.stop()
    guard let recording else { return }
    engine.mainMixerNode.removeTap(onBus: 0)
    recording.close()
    self.recording = nil
  }

  /// What the system says about the way of the sound to the ear.
  static func values() -> String {
    let session = AVAudioSession.sharedInstance()
    let ms = { (seconds: Double) in String(format: "%.1f ms", seconds * 1000) }
    let output = session.currentRoute.outputs.map(\.portType.rawValue).joined(separator: ", ")
    return "outputLatency \(ms(session.outputLatency)), "
      + "ioBufferDuration \(ms(session.ioBufferDuration)), "
      + "\(Int(session.sampleRate)) Hz, \(output)"
  }
}

/// The tap writes on a thread of its own. A WAV file is whole only once it is closed, and no buffer
/// may arrive after that.
private nonisolated final class Recording: @unchecked Sendable {
  private let lock = NSLock()
  private var file: AVAudioFile?
  private let name: String

  init(_ file: AVAudioFile) {
    self.file = file
    name = file.url.lastPathComponent
  }

  func write(_ buffer: AVAudioPCMBuffer) {
    lock.withLock { try? file?.write(from: buffer) }
  }

  func close() {
    lock.withLock { file = nil }
    log("recorded \(name)")
  }
}
