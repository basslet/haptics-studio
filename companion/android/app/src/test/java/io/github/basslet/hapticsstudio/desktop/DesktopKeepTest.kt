/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.desktop.DesktopRig.Companion.project
import io.github.basslet.hapticsstudio.desktop.DesktopRig.Companion.reply
import io.github.basslet.hapticsstudio.desktop.DesktopRig.Companion.sound
import io.github.basslet.hapticsstudio.playback.RenderedClip
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** An edit the phone cannot keep or read leaves the clip that worked, and says so. */
class DesktopKeepTest {
  private var rig = DesktopRig()
  private val project
    get() = rig.desktop.project

  private fun connectAndAnswer(): RenderedClip {
    rig.connect("a")
    rig.answer("a")
    return rig.clips.getValue("a")
  }

  /** An edit of the haptics and the sound of "a", which the phone holds. */
  private fun edit(announced: ByteArray, reply: ByteArray?) {
    rig.update("a", clip = "update", sound = announced)
    rig.emit("get_android", reply("android50", "clipId" to "a"))
    rig.emit("get_android", reply("android50plain", "clipId" to "a"))
    rig.answerSound("a", reply)
  }

  private fun expectKept(old: RenderedClip) {
    assertEquals(old, rig.clips["a"])
    assertEquals(listOf(File(old.sound!!.path).name), rig.cachedFiles)
    assertEquals(ClipLoading.FAILED, project.loading("a"))
    assertNull(project.lastChange.value)
  }

  private fun asksAgainAfterAReconnect() {
    rig.close()
    rig.desktop.wake()
    rig.emit("auth_granted")
    rig.link.take()
    rig.emit("current_project", project(listOf("a")))
    assertTrue("get_clip a" in rig.link.take())
  }

  @Test
  fun aSoundThatDoesNotFitTheCache() {
    rig = DesktopRig(cacheLimit = 8)
    val old = connectAndAnswer()
    val large = sound(2) + ByteArray(100)
    edit(large, large)
    expectKept(old)
    asksAgainAfterAReconnect()
  }

  @Test
  fun aSoundNoReaderOpens() {
    val old = connectAndAnswer()
    val garbage = "not a sound".toByteArray()
    edit(garbage, garbage)
    expectKept(old)
  }

  @Test
  fun aSoundTheDesktopCouldNotRead() {
    val old = connectAndAnswer()
    edit(sound(2), null)
    expectKept(old)
  }

  @Test
  fun anEditThatIsNeverAnswered() {
    val old = connectAndAnswer()
    rig.update("a", clip = "update")
    rig.advance(Timing.TRIES * Timing.REPLY_MS)
    expectKept(old)
  }

  @Test
  fun aLaterEditThatWorksClearsTheMark() {
    connectAndAnswer()
    edit(sound(2), null)
    edit(sound(3), sound(3))
    assertEquals(50, rig.clips["a"]?.shape?.lengthMs)
    assertEquals(ClipLoading.LOADED, project.loading("a"))
  }

  @Test
  fun renderingsOverTheMemoryLimitAreAskedForAgain() {
    project.heldLimit = 100
    rig.connect("a")
    rig.answer("a")
    assertNull(rig.clips["a"])
    assertEquals(ClipLoading.FAILED, project.loading("a"))
    assertEquals(emptyList<String>(), rig.cachedFiles)
    asksAgainAfterAReconnect()
  }

  /** An older desktop names no version, and a file can be written again as it was. */
  @Test
  fun aSoundThatComesAgainIsKeptAsItIs() {
    val cache = ClipCache(rig.folder, isSound = DesktopRig::isRiff)
    val large = sound() + ByteArray(200_000)
    val first = cache.store(large, null)!!
    assertEquals(first, cache.store(large.copyOf(), first))
    val changed = large.copyOf().also { it[it.size - 1] = 1 }
    assertNotEquals(first, cache.store(changed, first))
  }
}
