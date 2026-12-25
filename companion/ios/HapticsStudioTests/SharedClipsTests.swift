/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

private final class TestBundle {}

private struct Index: Decodable {
  struct Entry: Decodable {
    let name: String
    let use: String
    let file: String
    let sound: String?
  }
  let clips: [Entry]
}

/// The clips of `companion/shared`, as the app bundle carries them.
struct SharedClipsTests {
  private let folder = Bundle.main.bundleURL.appending(path: "clips")

  private func index() throws -> [Index.Entry] {
    let data = try Data(contentsOf: folder.appending(path: "index.json"))
    return try JSONDecoder().decode(Index.self, from: data).clips
  }

  private func isThere(_ name: String) -> Bool {
    FileManager.default.fileExists(atPath: folder.appending(path: name).path)
  }

  @Test func everyDemoIsThereWithItsSound() throws {
    let demos = try index().filter { $0.use == "demo" }
    #expect(
      demos.map(\.name) == [
        "Kick", "Switch", "Snow step", "Sword hit", "Gear", "Mallet", "Rowing", "Rain",
      ])
    for demo in demos {
      let sound = try #require(demo.sound, "\(demo.name) has no sound")
      #expect(isThere(sound), "\(sound) is missing")
    }
  }

  @Test func everyEntryHasItsFiles() throws {
    #expect(isThere("LICENSE.txt"), "the licence of the clips is missing")
    for clip in try index() {
      #expect(isThere(clip.file), "\(clip.file) is missing")
      if let sound = clip.sound {
        #expect(isThere(sound), "\(sound) is missing")
      }
    }
  }

  @Test func theExpectedResultsAreThere() {
    let bundle = Bundle(for: TestBundle.self)
    for unit in ["Shape", "Ring", "Dial", "PlayLogic", "Simpler", "Length", "Age"] {
      let url = bundle.url(forResource: unit, withExtension: "json", subdirectory: "expected")
      #expect(url != nil, "expected/\(unit).json is missing")
    }
  }
}
