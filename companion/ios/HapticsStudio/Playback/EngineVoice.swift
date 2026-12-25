/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import AVFoundation

/// One sound on its own node. Up to 30 s it is decoded ahead, a longer one is read from its
/// file while it plays.
final class EngineVoice: SoundVoice {
  private static let decodedSeconds = 30.0

  /// Replaced when the engine is.
  var node = AVAudioPlayerNode()
  var format: AVAudioFormat { file.processingFormat }

  private weak var owner: EngineSound?
  private let file: AVAudioFile
  /// The frames up to the trim.
  private let frames: AVAudioFrameCount
  let decoded: AVAudioPCMBuffer?
  /// Counts the plays and stops, so that an earlier long loop queues nothing more.
  private var number = 0
  /// A second of silence, or less where the period is shorter.
  private var silence: AVAudioPCMBuffer?

  private struct Unplayable: Error {}

  init(owner: EngineSound, url: URL, trimAt: Double?) throws {
    self.owner = owner
    file = try Self.file(url)
    let rate = file.processingFormat.sampleRate
    // The trim comes from the desktop: what does not lie inside the file is no trim.
    let trim = (trimAt ?? 0) * rate
    let trimmed = trim > 0 && trim < Double(file.length)
    // A damaged file can claim more frames than a count holds.
    let length = trimmed ? AVAudioFramePosition(trim) : file.length
    guard let frames = AVAudioFrameCount(exactly: length) else { throw Unplayable() }
    self.frames = frames
    guard frames > 0 else { throw Unplayable() }
    decoded =
      Double(frames) <= Self.decodedSeconds * rate ? try Self.read(file, frames, of: frames) : nil
  }

  /// The file behind `url`, if it holds a sound a voice can play.
  static func file(_ url: URL) throws -> AVAudioFile {
    let file = try AVAudioFile(forReading: url)
    // shortcut: mono and stereo only, the mixer raises on a layout it does not know; map the
    // channels down if a project ever brings surround sound.
    guard file.length > 0, file.processingFormat.channelCount <= 2 else { throw Unplayable() }
    return file
  }

  func play(everyMs: Int?, done: @escaping @MainActor () -> Void) -> Bool {
    guard let owner, owner.start() else { return false }
    owner.attach(self)
    stop()
    do {
      if let everyMs {
        let period = (Double(everyMs) * format.sampleRate / 1000).rounded(.down)
        guard let period = AVAudioFrameCount(exactly: period) else { return false }
        try loop(period)
      } else {
        // The system calls this off the main thread.
        schedule(frames, .dataPlayedBack) { @Sendable _ in Task { @MainActor in done() } }
      }
    } catch {
      return false
    }
    node.play()
    return true
  }

  func stop() {
    number += 1
    node.stop()
  }

  /// A short period is one buffer the system repeats; a long one is queued a round ahead.
  private func loop(_ period: AVAudioFrameCount) throws {
    guard period > 0 else { return }
    if Double(period) <= Self.decodedSeconds * format.sampleRate {
      node.scheduleBuffer(try round(period), at: nil, options: .loops)
    } else {
      let second = min(period, AVAudioFrameCount(format.sampleRate))
      let silence = Self.silent(format, second)
      self.silence = silence
      queue(period, number)
      queue(period, number)
    }
  }

  /// The sound, cut at the period or filled with silence up to it.
  private func round(_ period: AVAudioFrameCount) throws -> AVAudioPCMBuffer {
    let count = min(frames, period)
    // shortcut: a streamed sound in a short loop, so one far longer than its haptics, is read
    // at the press; decode its start ahead if that press is felt to be late.
    guard let decoded else { return try Self.read(file, count, of: period) }
    let round = Self.silent(format, period)
    let bytes = Int(count * format.streamDescription.pointee.mBytesPerFrame)
    for (from, to) in zip(
      UnsafeMutableAudioBufferListPointer(decoded.mutableAudioBufferList),
      UnsafeMutableAudioBufferListPointer(round.mutableAudioBufferList))
    {
      memcpy(to.mData!, from.mData!, bytes)
    }
    return round
  }

  /// One round of a long loop: the sound, then silence up to the period.
  private func queue(_ period: AVAudioFrameCount, _ play: Int) {
    guard let silence else { return }
    var left = period - min(frames, period)
    // The next round is queued when the player takes the last piece of this one.
    let again: @Sendable (AVAudioPlayerNodeCompletionCallbackType) -> Void = {
      [weak self] _ in
      Task { @MainActor in
        if let self, self.number == play { self.queue(period, play) }
      }
    }
    schedule(min(frames, period), .dataConsumed, left == 0 ? again : nil)
    while left > 0 {
      let length = min(left, silence.frameCapacity)
      left -= length
      // A silent buffer of the length that is still missing, at most one second.
      let piece = length == silence.frameCapacity ? silence : Self.silent(format, length)
      node.scheduleBuffer(
        piece, completionCallbackType: .dataConsumed,
        completionHandler: left == 0 ? again : nil)
    }
  }

  private func schedule(
    _ count: AVAudioFrameCount, _ type: AVAudioPlayerNodeCompletionCallbackType,
    _ then: (@Sendable (AVAudioPlayerNodeCompletionCallbackType) -> Void)?
  ) {
    if let decoded, count == frames {
      node.scheduleBuffer(decoded, completionCallbackType: type, completionHandler: then)
    } else {
      node.scheduleSegment(
        file, startingFrame: 0, frameCount: count, at: nil, completionCallbackType: type,
        completionHandler: then)
    }
  }

  private static func silent(_ format: AVAudioFormat, _ length: AVAudioFrameCount)
    -> AVAudioPCMBuffer
  {
    let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: length)!
    buffer.frameLength = length
    for audio in UnsafeMutableAudioBufferListPointer(buffer.mutableAudioBufferList) {
      memset(audio.mData, 0, Int(audio.mDataByteSize))
    }
    return buffer
  }

  /// A buffer of `length` frames: the first `count` from the file, silence after them.
  private static func read(
    _ file: AVAudioFile, _ count: AVAudioFrameCount, of length: AVAudioFrameCount
  ) throws -> AVAudioPCMBuffer {
    let buffer = silent(file.processingFormat, length)
    buffer.frameLength = 0
    if count > 0 {
      file.framePosition = 0
      try file.read(into: buffer, frameCount: count)
    }
    // Reading sets the length to what it read; what follows is still silent.
    buffer.frameLength = length
    return buffer
  }
}
