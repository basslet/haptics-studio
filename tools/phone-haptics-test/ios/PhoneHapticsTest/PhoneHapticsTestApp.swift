/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// What a phone does with fast haptics and sound, one cause at a time. See the README two folders
/// up.
@main
struct PhoneHapticsTestApp: App {
  var body: some Scene {
    WindowGroup { Screen() }
  }
}

private struct Screen: View {
  @State private var bench = Bench()
  @State private var clip = Clip.all[0]
  @State private var stopsBefore = true
  @State private var players = 1
  @State private var way = Way.restarted
  @State private var block = Block.usual
  @State private var audio = Speaker.values()
  @Environment(\.scenePhase) private var scenePhase

  var body: some View {
    Form {
      Section {
        Picker("Clip", selection: $clip) {
          ForEach(Clip.all, id: \.self) { Text($0.name).tag($0) }
        }
        Text(bench.status)
        Button("Stop", role: .destructive) { bench.stop() }
      }
      Section("Motor") {
        Toggle("Stop before each start", isOn: $stopsBefore)
        Picker("Players in turn", selection: $players) {
          ForEach(1..<4) { Text("\($0)").tag($0) }
        }
      }
      Section("20 hits, motor alone") {
        ForEach(Bench.periodsMs, id: \.self) { ms in
          Button("\(ms) ms apart") {
            bench.motorAlone(clip, every: ms, stopsBefore: stopsBefore, players: players)
          }
        }
      }
      Section("20 hits with sound, recorded") {
        Picker("Sound", selection: $way) {
          ForEach(Way.allCases, id: \.self) { Text($0.rawValue).tag($0) }
        }
        Picker("Block of sound", selection: $block) {
          ForEach(Block.allCases, id: \.self) { Text($0.rawValue).tag($0) }
        }
        ForEach(Bench.periodsMs, id: \.self) { ms in
          Button("\(ms) ms apart") { withSound([way], [block], [ms]) }
        }
        Button("All ways and blocks at 100, 64 and 50 ms") {
          withSound(Way.allCases, Block.allCases, [100, 64, 50])
        }
      }
      Section("One hit a second, block as above") {
        ForEach(MotorStart.allCases, id: \.self) { start in
          Button("Motor \(start.rawValue)") { bench.inStep(clip, start, block: block) }
        }
      }
      Section("Audio") {
        Text(audio)
        Button("Read the audio values") { readAudio() }
      }
    }
    .onAppear { readAudio() }
    .onChange(of: scenePhase) { _, phase in
      if phase == .background { bench.stop() }
    }
  }

  private func withSound(_ ways: [Way], _ blocks: [Block], _ periods: [Int]) {
    bench.withSound(
      clip, ways: ways, blocks: blocks, periods: periods, stopsBefore: stopsBefore,
      players: players)
  }

  private func readAudio() {
    audio = Speaker.values()
    log(audio)
  }
}
