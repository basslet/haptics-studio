/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// A clip as `Player` takes it, with its sound.
nonisolated struct Clip: Equatable, Sendable, Identifiable {
  let id: String
  var name: String
  var shape: Shape
  /// A file that changes is replaced as a whole, never rewritten: a running play reads it.
  var sound: URL?
  /// Seconds; the sound ends here. The haptics come cut already.
  var trimAt: Double?
}

/// The demos and the lesson clips the app carries, in the order of their index.
nonisolated struct ClipLibrary: Sendable {
  let demos: [Clip]
  let lessons: [Clip]

  init(folder: URL = Bundle.main.bundleURL.appending(path: "clips")) throws {
    let index = try Self.read(Index.self, folder.appending(path: "index.json"))
    let load = { (use: String) in
      try index.clips.filter { $0.use == use }.map { try Self.clip($0, in: folder) }
    }
    demos = try load("demo")
    lessons = try load("lesson")
  }

  private struct Index: Decodable {
    struct Entry: Decodable {
      let id, name, use, file: String
      let sound: String?
    }
    let clips: [Entry]
  }

  private struct File: Decodable { let haptic: Haptic }

  private static func read<T: Decodable>(_ type: T.Type, _ url: URL) throws -> T {
    try JSONDecoder().decode(type, from: Data(contentsOf: url))
  }

  private static func clip(_ entry: Index.Entry, in folder: URL) throws -> Clip {
    let file = try read(File.self, folder.appending(path: entry.file))
    return Clip(
      id: entry.id, name: entry.name, shape: Shape(haptic: file.haptic, trimAt: nil),
      sound: entry.sound.map { folder.appending(path: $0) })
  }
}
