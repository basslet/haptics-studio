/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

/// An edit the phone cannot keep or read leaves the clip that worked, and says so.
struct DesktopKeepTests {
  private let rig = DesktopRig()
  private var desktop: Desktop { rig.desktop }

  /// An edit of the haptics and the sound of "a", which the phone holds.
  private func edit(_ sound: Data?, reply: Data?) {
    rig.update("a", clip: "update", sound: sound)
    rig.emit("get_ahap", DesktopRig.reply("ahap50", ["clipId": "a"]))
    rig.emit("get_ahap", DesktopRig.reply("ahap50plain", ["clipId": "a"]))
    rig.answerSound("a", reply)
  }

  private func expectKept(_ old: RenderedClip) {
    #expect(desktop.clips["a"] == old)
    #expect(rig.cachedFiles == [old.sound!.lastPathComponent])
    #expect(desktop.loading("a") == .failed)
    #expect(desktop.lastChange == nil)
  }

  private func reconnect() {
    rig.close()
    desktop.wake()
    rig.emit("auth_granted")
    _ = rig.link.take()
    rig.emit("current_project", DesktopRig.project(["a"]))
  }

  private func connectAndAnswer() -> RenderedClip {
    rig.connect(["a"])
    rig.answer("a")
    return desktop.clips["a"]!
  }

  @Test func aSoundThatDoesNotFitTheCache() {
    rig.cacheLimit = 1000
    let old = connectAndAnswer()
    let large = DesktopRig.sound(2, frames: 2000)
    edit(large, reply: large)
    expectKept(old)
    reconnect()
    #expect(rig.link.take().contains("get_clip a"))
  }

  @Test func aSoundThatCannotBeWritten() throws {
    let old = connectAndAnswer()
    let files = FileManager.default
    try files.setAttributes([.posixPermissions: 0o500], ofItemAtPath: rig.folder.path())
    defer {
      try? files.setAttributes([.posixPermissions: 0o700], ofItemAtPath: rig.folder.path())
    }
    edit(DesktopRig.sound(2), reply: DesktopRig.sound(2))
    expectKept(old)
  }

  @Test func aSoundNoReaderOpens() {
    let old = connectAndAnswer()
    let garbage = Data("not a sound".utf8)
    edit(garbage, reply: garbage)
    expectKept(old)
  }

  @Test func aSoundTheDesktopCouldNotRead() {
    let old = connectAndAnswer()
    edit(DesktopRig.sound(2), reply: nil)
    expectKept(old)
  }

  @Test func aLaterEditThatWorksClearsTheMark() {
    _ = connectAndAnswer()
    edit(DesktopRig.sound(2), reply: nil)
    edit(DesktopRig.sound(3), reply: DesktopRig.sound(3))
    #expect(desktop.clips["a"]?.shape.lengthMs == 50)
    #expect(desktop.loading("a") == .loaded)
  }

  @Test func renderingsOverTheMemoryLimitAreAskedForAgain() {
    desktop.renderingLimit = 100
    rig.connect(["a"])
    rig.answer("a")
    #expect(desktop.clips["a"] == nil)
    #expect(desktop.loading("a") == .failed)
    #expect(rig.cachedFiles == [])
    reconnect()
    #expect(rig.link.take().contains("get_clip a"))
  }

  @Test func aSoundTooLargeForThePhoneIsNotKept() {
    let cache = ClipCache(folder: rig.folder)
    #expect(cache.store(Data(count: Limits.sound + 1), current: nil) == nil)
  }
}
