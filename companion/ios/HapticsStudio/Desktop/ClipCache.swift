/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import os

private let logger = Logger(
  subsystem: "io.github.basslet.hapticsstudio.companion", category: "ClipCache")

/// The sounds of the desktop's project, in the cache and nowhere else. No file is ever
/// rewritten: a changed sound is a new file, so a running play ends as it began.
final class ClipCache {
  static let projectFolder = URL.cachesDirectory.appending(path: "project")

  private let folder: URL
  private let limit: Int
  private var sizes: [URL: Int] = [:]

  /// Empties `folder`: what an earlier run left belongs to no project.
  init(folder: URL = projectFolder, limit: Int = Limits.cachedSounds) {
    self.folder = folder
    self.limit = limit
    clear()
  }

  /// `current` when it already holds these bytes; `nil` when they cannot be kept.
  func store(_ data: Data, current: URL?) -> URL? {
    if let current, sizes[current] == data.count,
      (try? Data(contentsOf: current, options: .mappedIfSafe)) == data
    {
      return current
    }
    let held = sizes.values.reduce(0, +) - (current.flatMap { sizes[$0] } ?? 0)
    guard data.count <= Limits.sound, held + data.count <= limit else {
      logger.error("A sound is too large to keep")
      return nil
    }
    // The name is ours: nothing the desktop sends becomes part of a path.
    let url = folder.appending(path: "\(UUID().uuidString).\(Self.type(data))")
    do {
      try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
      try data.write(to: url, options: .atomic)
    } catch {
      logger.error("A sound cannot be kept: \(error.localizedDescription)")
      return nil
    }
    sizes[url] = data.count
    return url
  }

  func remove(_ url: URL) {
    sizes[url] = nil
    try? FileManager.default.removeItem(at: url)
  }

  func clear() {
    sizes = [:]
    try? FileManager.default.removeItem(at: folder)
  }

  /// The extension, from the first bytes: the audio reader goes by it.
  private static func type(_ data: Data) -> String {
    let start = String(decoding: data.prefix(12), as: UTF8.self)
    if start.hasPrefix("RIFF") { return "wav" }
    if start.hasPrefix("FORM") { return "aif" }
    if start.hasPrefix("OggS") { return "ogg" }
    if start.hasPrefix("ID3") || data.first == 0xFF { return "mp3" }
    return "audio"
  }
}
