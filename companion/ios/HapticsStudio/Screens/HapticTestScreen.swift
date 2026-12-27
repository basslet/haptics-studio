/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

#if DEBUG
  import AVFoundation
  import SwiftUI
  import os

  private let logger = Logger(
    subsystem: "io.github.basslet.hapticsstudio.companion", category: "HapticTest")

  /// Plays single causes on the motor and writes every start to the log.
  @Observable
  final class HapticBench {
    static let periodsMs = [200, 150, 100, 80, 64, 50]
    private static let count = 20

    private let motor = HapticMotor()
    private let player: Player
    private var voices: [any MotorVoice] = []
    private var run: Task<Void, Never>?
    /// The bench's own loudspeaker, past `Player`.
    @ObservationIgnored private lazy var sound = EngineSound()
    private var heard: EngineVoice?
    private(set) var playing = ""

    /// How a hit starts its sound.
    enum Way: String, CaseIterable {
      case today = "Stopped, started"
      case running = "Never stopped, next block"
      case exact = "Never stopped, exact time"
    }

    init(player: Player) { self.player = player }

    func stop() {
      run?.cancel()
      for voice in voices { voice.stop() }
      heard?.stop()
      heard = nil
      player.perform(.stop, repeats: false)
    }

    /// The motor alone, past `Player`: the same clip every `periodMs`, on `players` in turn.
    func hits(_ clip: RenderedClip, every periodMs: Int, stopsBefore: Bool, players: Int) {
      stop()
      voices = (0..<players).compactMap { _ in
        clip.ahap.flatMap { motor.prepare($0, lengthMs: clip.shape.lengthMs) }
      }
      guard !voices.isEmpty else {
        logger.notice("\(clip.id, privacy: .public): nothing to play")
        return
      }
      logger.notice(
        """
        \(clip.id, privacy: .public), \(Self.count) hits every \(periodMs) ms, \
        \(stopsBefore ? "with" : "no", privacy: .public) stop before, \(self.voices.count) players
        """)
      repeated(every: periodMs) { [voices] hit in
        if stopsBefore, hit > 0 { voices[(hit - 1) % voices.count].stop() }
        voices[hit % voices.count].play(repeats: false)
      }
    }

    /// What a turn of the ring plays every `periodMs`: through `Player`, with the clip's sound.
    func ring(_ clip: RenderedClip, every periodMs: Int) {
      stop()
      player.open(clip)
      logger.notice(
        """
        \(clip.id, privacy: .public), \(Self.count) hits every \(periodMs) ms as the ring, \
        \(self.player.hasSound ? "with" : "no", privacy: .public) sound, \
        \(Self.audio(), privacy: .public)
        """)
      repeated(every: periodMs) { [player] _ in
        player.perform(.start, repeats: false, asDesigned: true)
      }
    }

    /// The clip on one motor player and one sound of the bench.
    private func parts(_ clip: RenderedClip) -> (any MotorVoice, EngineVoice, AVAudioPCMBuffer)? {
      guard let feel = clip.ahap.flatMap({ motor.prepare($0, lengthMs: clip.shape.lengthMs) }),
        let voice = clip.sound.flatMap({ sound.prepare($0, trimAt: clip.trimAt) }) as? EngineVoice,
        let buffer = voice.decoded
      else {
        logger.notice("\(clip.name, privacy: .public): no motor or no sound")
        return nil
      }
      voices = [feel]
      heard = voice
      return (feel, voice, buffer)
    }

    /// One way after the other, each with the usual and with a small block of sound.
    func withSound(_ clip: RenderedClip, _ ways: [Way], small: [Bool], every periods: [Int]) {
      stop()
      run = Task {
        for small in small {
          for way in ways {
            for ms in periods {
              await hits(clip, way, small: small, every: ms)
              if Task.isCancelled { return }
            }
          }
        }
        playing = "Done"
        logger.notice("all runs done")
      }
    }

    private func hits(_ clip: RenderedClip, _ way: Way, small: Bool, every periodMs: Int) async {
      let session = AVAudioSession.sharedInstance()
      try? session.setPreferredIOBufferDuration(small ? 0.005 : 1024.0 / 48000)
      // The system takes a moment to change it, and stops the engine for it.
      try? await Task.sleep(for: .milliseconds(1000))
      if Task.isCancelled { return }
      guard sound.start(), let (feel, voice, buffer) = parts(clip) else { return }
      playing = "\(way.rawValue), \(small ? "small" : "usual") block, \(periodMs) ms"
      logger.notice(
        """
        run \(clip.name, privacy: .public), \(self.playing, privacy: .public), \
        \(Self.audio(), privacy: .public)
        """)
      let mixer = sound.engine.mainMixerNode
      record(mixer, "\(way)-\(small ? "small" : "usual")-\(periodMs)")
      let lead = session.ioBufferDuration + 0.005
      if way != .today { voice.node.play() }
      await each(periodMs) { hit in
        if hit > 0 { feel.stop() }
        feel.play(repeats: false)
        switch way {
        case .today: _ = voice.play(everyMs: nil) {}
        case .running: voice.node.scheduleBuffer(buffer, at: nil, options: .interrupts)
        case .exact: voice.node.scheduleBuffer(buffer, at: Self.time(lead), options: .interrupts)
        }
      }
      try? await Task.sleep(for: .milliseconds(300))
      mixer.removeTap(onBus: 0)
      voice.stop()
    }

    private static func time(_ later: Double) -> AVAudioTime {
      AVAudioTime(hostTime: mach_absolute_time() + AVAudioTime.hostTime(forSeconds: later))
    }

    /// Writes what the engine plays to a file, to measure the time between the hits.
    private func record(_ mixer: AVAudioMixerNode, _ name: String) {
      let url = URL.documentsDirectory.appending(path: "hits-\(name).caf")
      let format = mixer.outputFormat(forBus: 0)
      guard let file = try? AVAudioFile(forWriting: url, settings: format.settings) else {
        logger.notice("no recording")
        return
      }
      mixer.installTap(onBus: 0, bufferSize: 1024, format: format) { @Sendable buffer, _ in
        try? file.write(from: buffer)
      }
    }

    enum Motor: String, CaseIterable {
      case atOnce = "at once, as today"
      case withPlayer = "when the sound leaves the app"
      case withEar = "after the output's delay too"
    }

    /// One hit a second, its sound at an exact time.
    func inStep(_ clip: RenderedClip, _ when: Motor) {
      stop()
      guard sound.start(), let (feel, voice, buffer) = parts(clip) else { return }
      let session = AVAudioSession.sharedInstance()
      let lead = session.ioBufferDuration + 0.005
      let wait =
        switch when {
        case .atOnce: 0.0
        case .withPlayer: lead
        case .withEar: lead + session.outputLatency
        }
      logger.notice(
        """
        in step \(clip.name, privacy: .public), motor \(when.rawValue, privacy: .public), \
        \(wait * 1000, format: .fixed(precision: 1)) ms after the press, \
        sound \(lead * 1000, format: .fixed(precision: 1)) ms, \(Self.audio(), privacy: .public)
        """)
      voice.node.play()
      repeated(every: 1000) { _ in
        let due = ContinuousClock.now + .seconds(wait)
        voice.node.scheduleBuffer(buffer, at: Self.time(lead), options: .interrupts)
        guard wait > 0 else { return feel.play(repeats: false) }
        Task {
          try? await ContinuousClock().sleep(until: due, tolerance: .zero)
          feel.play(repeats: false)
        }
      }
    }

    /// What the system says about the way of the sound to the ear.
    static func audio() -> String {
      let session = AVAudioSession.sharedInstance()
      let ms = { (seconds: Double) in String(format: "%.1f ms", seconds * 1000) }
      let output = session.currentRoute.outputs.map(\.portType.rawValue).joined(separator: ", ")
      return "outputLatency \(ms(session.outputLatency)), "
        + "ioBufferDuration \(ms(session.ioBufferDuration)), "
        + "\(Int(session.sampleRate)) Hz, \(output)"
    }

    private func repeated(every ms: Int, _ play: @escaping (Int) -> Void) {
      run = Task { await each(ms, play) }
    }

    private func each(_ ms: Int, _ play: (Int) -> Void) async {
      let clock = ContinuousClock()
      let start = clock.now
      for hit in 0..<Self.count {
        let due = start + .milliseconds(ms * (hit + 1))
        try? await clock.sleep(until: due, tolerance: .zero)
        if Task.isCancelled { return }
        let at = clock.now
        play(hit)
        let late = (at - due) / .milliseconds(1)
        let took = (clock.now - at) / .milliseconds(1)
        logger.notice(
          "hit \(hit + 1) \(late, format: .fixed(precision: 1)) ms late, called for \(took, format: .fixed(precision: 1)) ms"
        )
      }
    }
  }

  /// Only in debug builds, with `-hapticTest YES`: what the motor of a phone can do, one cause at
  /// a time. Its words are not translated, so they stay out of the String Catalog.
  struct HapticTestScreen: View {
    let clips: [RenderedClip]
    @State private var bench: HapticBench
    @State private var clipID: String
    @State private var players = 1
    @State private var stopsBefore = true
    @State private var audio = HapticBench.audio()
    @State private var way = HapticBench.Way.exact
    @State private var small = false
    @Environment(\.scenePhase) private var scenePhase

    static var isAskedFor: Bool { UserDefaults.standard.bool(forKey: "hapticTest") }

    init(model: PlayModel) {
      clips =
        model.clips + model.library.filter { clip in !model.clips.contains { $0.id == clip.id } }
      _bench = State(initialValue: HapticBench(player: model.player))
      _clipID = State(initialValue: model.clips.first?.id ?? "")
    }

    var body: some View {
      Form {
        Picker(selection: $clipID) {
          ForEach(clips) { Text(verbatim: $0.name).tag($0.id) }
        } label: {
          Text(verbatim: "Clip")
        }
        Section {
          Picker(selection: $players) {
            ForEach(1..<4) { Text(verbatim: "\($0)").tag($0) }
          } label: {
            Text(verbatim: "Players in turn")
          }
          Toggle(isOn: $stopsBefore) { Text(verbatim: "Stop before each hit") }
          ForEach(HapticBench.periodsMs, id: \.self) { ms in
            button("Motor alone, \(ms) ms apart") {
              bench.hits($0, every: ms, stopsBefore: stopsBefore, players: players)
            }
          }
        }
        Section {
          button("All ways with sound, one after another") {
            bench.withSound(
              $0, HapticBench.Way.allCases, small: [false, true], every: [100, 64, 50])
          }
          Text(verbatim: bench.playing)
          Picker(selection: $way) {
            ForEach(HapticBench.Way.allCases, id: \.self) { Text(verbatim: $0.rawValue).tag($0) }
          } label: {
            Text(verbatim: "Sound")
          }
          Toggle(isOn: $small) { Text(verbatim: "Small block of sound") }
          ForEach([100, 64, 50], id: \.self) { ms in
            button("With sound, \(ms) ms apart") {
              bench.withSound($0, [way], small: [small], every: [ms])
            }
          }
          ForEach(HapticBench.Motor.allCases, id: \.self) { when in
            button("In step: motor \(when.rawValue)") { bench.inStep($0, when) }
          }
        }
        Section {
          ForEach(HapticBench.periodsMs, id: \.self) { ms in
            button("As the ring, \(ms) ms apart") { bench.ring($0, every: ms) }
          }
          // Slowly enough for a microphone to tell each hit.
          button("For a recording") { bench.ring($0, every: max(1500, $0.shape.lengthMs + 500)) }
          Button {
            audio = HapticBench.audio()
            logger.notice("\(audio, privacy: .public)")
          } label: {
            Text(verbatim: "Read the audio values")
          }
          Text(verbatim: audio)
        }
        Button {
          bench.stop()
        } label: {
          Text(verbatim: "Stop")
        }
      }
      .preferredColorScheme(.dark)
      .onAppear { logger.notice("\(audio, privacy: .public)") }
      .onChange(of: scenePhase) { _, phase in
        if phase == .background { bench.stop() }
      }
    }

    private func button(_ title: String, _ action: @escaping (RenderedClip) -> Void) -> some View {
      Button {
        if let clip = clips.first(where: { $0.id == clipID }) { action(clip) }
      } label: {
        Text(verbatim: title)
      }
    }
  }
#endif
