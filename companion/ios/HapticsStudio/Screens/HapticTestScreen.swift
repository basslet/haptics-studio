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
  final class HapticBench {
    static let periodsMs = [200, 150, 100, 80, 64, 50]
    private static let count = 20

    private let motor = HapticMotor()
    private let player: Player
    private var voices: [any MotorVoice] = []
    private var run: Task<Void, Never>?

    init(player: Player) { self.player = player }

    func stop() {
      run?.cancel()
      for voice in voices { voice.stop() }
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
      run = Task {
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
