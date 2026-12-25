/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import AVFoundation
import CoreHaptics
import Testing

@testable import HapticsStudio

private let rate = 8000.0

/// The real loudspeaker, rendered into memory instead of a device.
private final class Speaker {
  private(set) var engine = AVAudioEngine()
  lazy var sound = EngineSound { [unowned self] in
    engine = AVAudioEngine()
    let format = AVAudioFormat(standardFormatWithSampleRate: rate, channels: 1)!
    try! engine.enableManualRenderingMode(.offline, format: format, maximumFrameCount: 4096)
    return engine
  }

  /// Which parts of the next `seconds` are not silent, as ranges of seconds to a tenth.
  func heard(_ seconds: Double) throws -> [ClosedRange<Double>] {
    try loudParts((0..<Int(seconds * rate / 800)).map { _ in try isLoud() })
  }

  /// As `heard`, no faster than a file is read from disk: a streamed sound needs that.
  func streamed(_ seconds: Double) async throws -> [ClosedRange<Double>] {
    var blocks: [Bool] = []
    for _ in 0..<Int(seconds * rate / 800) {
      try await Task.sleep(for: .milliseconds(4))
      blocks.append(try isLoud())
    }
    return loudParts(blocks)
  }

  private func isLoud() throws -> Bool {
    let buffer = AVAudioPCMBuffer(pcmFormat: engine.manualRenderingFormat, frameCapacity: 800)!
    #expect(try engine.renderOffline(800, to: buffer) == .success)
    let samples = UnsafeBufferPointer(start: buffer.floatChannelData![0], count: 800)
    return samples.contains { abs($0) > 0.1 }
  }

  private func loudParts(_ blocks: [Bool]) -> [ClosedRange<Double>] {
    blocks.indices.filter { blocks[$0] }.reduce(into: []) { ranges, block in
      let (from, to) = (Double(block) / 10, Double(block + 1) / 10)
      if let last = ranges.last, last.upperBound >= from - 0.001 {
        ranges[ranges.count - 1] = last.lowerBound...to
      } else {
        ranges.append(from...to)
      }
    }
  }
}

/// A sound of one loud value, so that where it is heard is plain.
private func wav(seconds: Double) throws -> URL {
  let url = FileManager.default.temporaryDirectory.appending(path: "\(UUID()).wav")
  let format = AVAudioFormat(standardFormatWithSampleRate: rate, channels: 1)!
  let frames = AVAudioFrameCount(seconds * rate)
  let file = try AVAudioFile(forWriting: url, settings: format.settings)
  if frames > 0 {
    let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frames)!
    buffer.frameLength = frames
    for index in 0..<Int(frames) { buffer.floatChannelData![0][index] = 0.5 }
    try file.write(from: buffer)
  }
  return url
}

/// One at a time: every instance hears the notifications the others post.
@Suite(.serialized) struct EngineSoundTests {
  @Test func aSoundPlaysToItsEndAndSaysSo() async throws {
    let speaker = Speaker()
    let voice = try #require(speaker.sound.prepare(try wav(seconds: 0.3), trimAt: nil))
    var over = false
    #expect(voice.play(everyMs: nil) { over = true })
    #expect(try speaker.heard(1) == [0...0.3])
    for _ in 0..<100 where !over { try await Task.sleep(for: .milliseconds(20)) }
    #expect(over)
  }

  @Test func aTrimmedSoundEndsAtTheTrim() throws {
    let speaker = Speaker()
    let voice = try #require(speaker.sound.prepare(try wav(seconds: 1), trimAt: 0.4))
    #expect(voice.play(everyMs: nil) {})
    #expect(try speaker.heard(1.5) == [0...0.4])
  }

  @Test func inLoopAShorterSoundIsFilledWithSilence() throws {
    let speaker = Speaker()
    let voice = try #require(speaker.sound.prepare(try wav(seconds: 0.3), trimAt: nil))
    #expect(voice.play(everyMs: 1000) {})
    #expect(try speaker.heard(2.5) == [0...0.3, 1...1.3, 2...2.3])
    voice.stop()
    #expect(try speaker.heard(1) == [])
  }

  @Test func inLoopALongerSoundIsCut() throws {
    let speaker = Speaker()
    let voice = try #require(speaker.sound.prepare(try wav(seconds: 2), trimAt: nil))
    #expect(voice.play(everyMs: 500) {})
    #expect(try speaker.heard(1.5) == [0...1.5])
  }

  @Test(arguments: [(sound: 0.5, period: 40.0), (sound: 31.0, period: 32.0)])
  func aLongLoopKeepsItsPeriod(sound: Double, period: Double) async throws {
    let speaker = Speaker()
    let voice = try #require(speaker.sound.prepare(try wav(seconds: sound), trimAt: nil))
    #expect(voice.play(everyMs: Int(period * 1000)) {})
    try await Task.sleep(for: .milliseconds(200))
    var heard: [ClosedRange<Double>] = []
    // The next round is queued while this one plays, so the test lets the player ask for it.
    for round in 0..<4 {
      let start = Double(round) * period
      let part = sound > 30 ? try await speaker.streamed(period) : try speaker.heard(period)
      heard += part.map { $0.lowerBound + start...$0.upperBound + start }
      try await Task.sleep(for: .milliseconds(200))
    }
    let expected = (0..<4).map { Double($0) * period...Double($0) * period + sound }
    #expect(heard.map { $0.lowerBound.rounded() } == expected.map { $0.lowerBound.rounded() })
    #expect(heard.map { $0.upperBound.rounded() } == expected.map { $0.upperBound.rounded() })
    voice.stop()
    #expect(try speaker.heard(1) == [])
  }

  @Test func aSoundOfTenMinutesPlays() async throws {
    let speaker = Speaker()
    let voice = try #require(speaker.sound.prepare(try wav(seconds: 600), trimAt: nil))
    #expect(voice.play(everyMs: nil) {})
    try await Task.sleep(for: .milliseconds(200))
    #expect(try await speaker.streamed(2) == [0...2])
  }

  @Test func whatCannotBeReadIsNoSound() throws {
    let speaker = Speaker()
    let garbage = FileManager.default.temporaryDirectory.appending(path: "\(UUID()).wav")
    try Data("not a sound".utf8).write(to: garbage)
    #expect(speaker.sound.prepare(garbage, trimAt: nil) == nil)
    #expect(speaker.sound.prepare(URL(filePath: "/no/such.wav"), trimAt: nil) == nil)
    #expect(speaker.sound.prepare(try wav(seconds: 0), trimAt: nil) == nil)
  }

  /// The trim comes from the desktop.
  @Test(arguments: [1e300, .infinity, .nan, -1])
  func anImpossibleTrimIsNoTrim(trimAt: Double) throws {
    let speaker = Speaker()
    let voice = try #require(speaker.sound.prepare(try wav(seconds: 0.3), trimAt: trimAt))
    #expect(voice.play(everyMs: nil) {})
    #expect(try speaker.heard(1) == [0...0.3])
  }

  @Test func aSoundWithMoreThanTwoChannelsIsNoSound() throws {
    let layout = AVAudioChannelLayout(layoutTag: kAudioChannelLayoutTag_MPEG_5_1_A)!
    let format = AVAudioFormat(standardFormatWithSampleRate: rate, channelLayout: layout)
    let url = FileManager.default.temporaryDirectory.appending(path: "\(UUID()).wav")
    do {
      let file = try AVAudioFile(forWriting: url, settings: format.settings)
      let buffer = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: 800)!
      buffer.frameLength = 800
      try file.write(from: buffer)
    }
    let speaker = Speaker()
    #expect(speaker.sound.prepare(url, trimAt: nil) == nil)
  }

  @Test func anInterruptionAndUnpluggedHeadphonesCutAndPlayingWorksAfter() throws {
    let speaker = Speaker()
    let voice = try #require(speaker.sound.prepare(try wav(seconds: 0.3), trimAt: nil))
    var cuts = 0
    speaker.sound.onInterrupted = { cuts += 1 }
    let center = NotificationCenter.default
    let session = AVAudioSession.sharedInstance()
    center.post(
      name: AVAudioSession.interruptionNotification, object: session,
      userInfo: [
        AVAudioSessionInterruptionTypeKey: AVAudioSession.InterruptionType.began.rawValue
      ])
    #expect(cuts == 1)
    center.post(
      name: AVAudioSession.routeChangeNotification, object: session,
      userInfo: [
        AVAudioSessionRouteChangeReasonKey:
          AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue
      ])
    #expect(cuts == 2)
    center.post(
      name: AVAudioSession.routeChangeNotification, object: session,
      userInfo: [
        AVAudioSessionRouteChangeReasonKey:
          AVAudioSession.RouteChangeReason.newDeviceAvailable.rawValue
      ])
    #expect(cuts == 2)
    // A change of the output stops the engine.
    speaker.engine.stop()
    center.post(name: .AVAudioEngineConfigurationChange, object: speaker.engine)
    #expect(cuts == 3)
    #expect(voice.play(everyMs: nil) {})
    #expect(try speaker.heard(1) == [0...0.3])
  }

  @Test func afterAResetASoundPlaysOnAFreshEngine() throws {
    let speaker = Speaker()
    let voice = try #require(speaker.sound.prepare(try wav(seconds: 0.3), trimAt: nil))
    var cuts = 0
    speaker.sound.onInterrupted = { cuts += 1 }
    let old = speaker.engine
    NotificationCenter.default.post(
      name: AVAudioSession.mediaServicesWereResetNotification,
      object: AVAudioSession.sharedInstance())
    #expect(cuts == 1)
    #expect(speaker.engine !== old)
    #expect(voice.play(everyMs: nil) {})
    #expect(try speaker.heard(1) == [0...0.3])
  }

  @Test func theSessionPlaysInSilentModeAndMixes() {
    let speaker = Speaker()
    _ = speaker.sound
    let session = AVAudioSession.sharedInstance()
    #expect(session.category == .playback)
    #expect(session.categoryOptions.contains(.mixWithOthers))
  }

  /// A demo plays from the app bundle alone.
  @Test func everyDemoIsHeard() throws {
    for demo in try ClipLibrary().demos {
      let engine = AVAudioEngine()
      let format = AVAudioFormat(standardFormatWithSampleRate: 48000, channels: 2)!
      try engine.enableManualRenderingMode(.offline, format: format, maximumFrameCount: 4096)
      let player = Player(motor: HapticMotor(), sound: EngineSound { engine }) { _, _ in }
      player.open(demo)
      #expect(player.hasSound, "\(demo.name)")
      player.perform(.start, repeats: false)
      let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 4096)!
      var peak: Float = 0
      for _ in 0..<12 {
        #expect(try engine.renderOffline(4096, to: buffer) == .success)
        let samples = UnsafeBufferPointer(start: buffer.floatChannelData![0], count: 4096)
        peak = max(peak, samples.map(abs).max() ?? 0)
      }
      #expect(peak > 0.01, "\(demo.name)")
    }
  }
}

struct HapticMotorTests {
  /// The simulator is a device without haptics, as an iPad is.
  @Test func withoutHapticsNothingIsPreparedAndNothingFails() throws {
    let motor = HapticMotor()
    #expect(!motor.isAvailable)
    let kick = try #require(try ClipLibrary().demos.first)
    #expect(motor.prepare(try #require(kick.ahap), lengthMs: kick.shape.lengthMs) == nil)
  }

  /// Ten minutes of a curve with a point every 10 ms.
  @Test func coreHapticsTakesAClipOfTenMinutes() throws {
    let points = (0...60_000).map {
      Ahap.ControlPoint(value: Double($0 % 2), time: Double($0) / 100)
    }
    let events = (0..<20).map {
      Ahap.Item(
        event: .init(
          duration: 30, parameters: [], type: "HapticContinuous", time: Double($0) * 30))
    }
    let curve = Ahap.Curve(points: points, id: "HapticIntensityControl", time: 0)
    let taken = try HapticMotor.pattern(
      .init(items: [.init(curve: curve)] + events, version: 1))
    #expect(taken.duration >= 600)
  }

  @Test func coreHapticsTakesEveryRenderingOfTheSharedClips() throws {
    let library = try ClipLibrary()
    let clips = library.demos + library.lessons
    #expect(!clips.isEmpty)
    for clip in clips {
      for ahap in [try #require(clip.ahap), try #require(clip.withoutEmphasis)] {
        for pattern in [ahap.continuous, ahap.transients].compactMap({ $0 }) {
          let taken = try HapticMotor.pattern(pattern)
          #expect(taken.duration > 0, "\(clip.name)")
        }
      }
    }
  }
}

struct ClipLibraryTests {
  @Test func demosAndLessonClipsInTheOrderOfTheIndex() throws {
    let library = try ClipLibrary()
    #expect(
      library.demos.map(\.id) == [
        "kick", "switch", "snow_step", "sword_hit", "gear", "mallet", "rowing", "rain",
      ])
    #expect(library.lessons.first?.id == "strong")
    #expect(library.lessons.last?.id == "oar")
    #expect(library.lessons.count == 11)
    for clip in library.demos + library.lessons {
      #expect(clip.shape.lengthMs > 0, "\(clip.name)")
      #expect(clip.ahap != nil && clip.withoutEmphasis != nil, "\(clip.name)")
      if let sound = clip.sound {
        #expect(FileManager.default.fileExists(atPath: sound.path), "\(clip.name)")
      }
    }
    #expect(library.lessons.first?.sound == nil)
    #expect(library.demos.first?.name == "Kick")
    #expect(library.demos.first?.shape.lengthMs == 785)
  }
}
