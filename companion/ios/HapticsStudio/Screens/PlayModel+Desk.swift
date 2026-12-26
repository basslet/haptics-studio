/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// What Play says about the open clip and the computer, and the way to it.
extension PlayModel {
  /// The panel for a paired phone, else the way in.
  func openConnection() {
    panel = desk.isPaired ? .connect : .pair
  }

  /// Why there is nothing of the open clip to play yet, or `nil`.
  var missing: LocalizedStringResource? {
    guard let openID, (clip?.shape.lengthMs ?? 0) == 0 else { return nil }
    return switch desk.states[openID] {
    case .loading: "loading"
    case .failed: "could not be loaded"
    case .loaded, .noSound, nil: nil
    }
  }

  /// The length of the clip, counting while it plays, what is missing of it, and how old the
  /// last change is.
  var lengthLine: LocalizedStringResource { lengthLine(at: Date()) }

  func lengthLine(at date: Date) -> LocalizedStringResource {
    let elapsed = mode == .scroll || playing != .play ? nil : elapsed(.play)
    return line(elapsedMs: elapsed, age: { Age.text(seconds: $0) }, at: date)
  }

  /// The line as a screen reader says it.
  func spokenLine(at date: Date) -> LocalizedStringResource {
    line(elapsedMs: nil, age: { Age.spoken(seconds: $0) }, at: date)
  }

  /// The value of a control: without what changes by itself, or a screen reader never ends.
  var spokenLength: LocalizedStringResource { line(elapsedMs: nil, age: nil, at: Date()) }

  private func line(
    elapsedMs elapsed: Double?, age: ((Int) -> LocalizedStringResource)?, at date: Date
  ) -> LocalizedStringResource {
    let lengthMs = shown(.play)?.shape.lengthMs ?? 0
    let inTurn =
      mode == .loop ? elapsed?.truncatingRemainder(dividingBy: Double(lengthMs)) : elapsed
    var line = missing ?? Length.text(lengthMs: lengthMs, elapsedMs: inTurn)
    let isPlayable = missing == nil && lengthMs > 0
    if isPlayable {
      if !player.hasSound {
        line = "\(String(localized: line)), no sound"
      } else if forcedVolumeZero ?? player.isVolumeZero {
        line = "\(String(localized: line)), volume off"
      }
      if let openID, desk.states[openID] == .failed {
        line = "\(String(localized: line)), the change could not be loaded"
      }
    }
    guard let age else { return line }
    if desk.isRetrying { return "\(String(localized: line)), trying again" }
    guard isPlayable, let seconds = changeAge(of: openID, at: date) else { return line }
    return "\(String(localized: line)), updated \(String(localized: age(seconds)))"
  }

  /// Seconds since this clip was last changed on the computer, while that says something: a
  /// lost connection brings no changes.
  func changeAge(of id: String?, at date: Date) -> Int? {
    guard let change = desk.change, change.clipID == id, desk.note != .lost else { return nil }
    return max(0, Int(date.timeIntervalSince(change.at)))
  }
}
