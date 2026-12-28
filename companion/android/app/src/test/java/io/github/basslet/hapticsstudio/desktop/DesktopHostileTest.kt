/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.desktop.DesktopRig.Companion.reply
import io.github.basslet.hapticsstudio.desktop.DesktopRig.Companion.sound
import io.socket.thread.EventThread
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The desktop is not trusted. */
class DesktopHostileTest {
  private val rig = DesktopRig()

  @Test
  fun wrongTypesDoNoHarm() {
    rig.connect("a")
    val wrong =
        listOf<Any?>(
            null,
            7,
            "text",
            JSONArray("[1,2]"),
            JSONObject.NULL,
            JSONObject("""{"clipId":7,"clips":"no","id":[],"currentClipId":1}"""),
            JSONObject("""{"clipId":"a","haptic":5,"audio":"x","id":"p","clips":1}"""),
            JSONObject("""{"clipId":"a","haptic":"{","status":1}"""),
        )
    val events =
        listOf(
            "current_project",
            "current_clip",
            "get_clip",
            "clip_update",
            "get_audio_binary",
            "auth_request",
        )
    for (event in events) wrong.forEach { rig.emit(event, it) }
    assertEquals(ConnectionState.Connected(STUDIO), rig.state)
    assertEquals(listOf("a"), rig.desktop.project.project.value?.clips?.map { it.clipId })
    assertTrue(rig.clips.isEmpty())
  }

  private fun clipMessage(haptic: String) =
      Message.read("get_clip", JSONObject().put("clipId", "a").put("haptic", haptic))

  private fun haptic(time: String) =
      """{"signals":{"continuous":{"envelopes":{"amplitude":[{"time":$time,"amplitude":1}]}}}}"""

  @Test
  fun impossibleNumbersMakeAnEmptyClip() {
    for (time in listOf("4000", "-1", "\"NaN\"")) {
      val message = clipMessage(haptic(time)) as Message.ClipReply
      assertEquals(time, 0, message.data?.shape?.lengthMs)
    }
  }

  @Test
  fun aHugeOrDeeplyNestedClipIsNotRead() {
    assertNull(clipMessage(haptic("1") + " ".repeat(Limits.HAPTIC)))
    assertNull(clipMessage("""{"a":""" + "[".repeat(100_000)))
  }

  @Test
  fun aClipIdWithPathPartsStaysInTheCache() {
    for (id in listOf("../../escape", "/etc/passwd", "a/b/..", "..")) {
      val rig = DesktopRig()
      rig.connect(id)
      rig.answer(id)
      assertEquals(rig.folder, File(rig.clips[id]!!.sound!!.path).parentFile)
      assertEquals(listOf("project"), rig.folder.parentFile!!.list()!!.toList())
    }
  }

  @Test
  fun soundsDoNotFillThePhone() {
    val cache = ClipCache(rig.folder, limit = 10, isSound = DesktopRig::isRiff)
    val first = cache.store(sound(), null)
    assertNotNull(first)
    assertNull(cache.store(ByteArray(6), null))
    // A replacement makes room for itself.
    assertNotNull(cache.store(sound() + ByteArray(5), first))
  }

  @Test
  fun aSoundThatCannotBeKeptLeavesTheHaptics() {
    val full = DesktopRig(cacheLimit = 1)
    full.connect("a")
    full.answer("a")
    assertEquals(1000, full.clips["a"]?.shape?.lengthMs)
    assertNull(full.clips["a"]?.sound)
    assertEquals(ClipLoading.FAILED, full.desktop.project.loading("a"))
  }

  @Test
  fun thousandsOfClipsAreCutAndAskedForAFewAtATime() {
    rig.connect(*Array(20_000) { "clip-$it" })
    assertEquals(Limits.CLIPS, rig.desktop.project.project.value?.clips?.size)
    assertEquals(1 + Timing.CLIPS_AT_ONCE, rig.link.take().size)
  }

  @Test
  fun aListThatRepeatsAClipHoldsItOnce() {
    rig.connect("a", "a")
    assertEquals(listOf("a"), rig.desktop.project.project.value?.clips?.map { it.clipId })
  }

  @Test
  fun nothingIsTakenBeforeThePhoneIsLetIn() {
    rig.desktop.connect(STUDIO)
    rig.emit("auth_required")
    rig.emit("current_project", DesktopRig.project(listOf("a")))
    rig.emit("auth_request", JSONObject().put("status", "error"))
    assertNull(rig.desktop.project.project.value)
    assertEquals(ConnectionState.CodeWrong(STUDIO), rig.state)
  }

  @Test
  fun aMessageTooDeepOrTooLongNeverReachesTheParser() {
    assertFalse(tooMuch("""42["a",{"b":"[[[[ \" {{{{","c":[1]}]""" + " ".repeat(100)))
    assertFalse(tooMuch("\"" + "[".repeat(100) + "\""))
    assertTrue(tooMuch("[".repeat(Limits.DEPTH + 1)))
    assertTrue(tooMuch(" ".repeat(Limits.MESSAGE + 1)))
    var heard = 0
    var cut = 0
    val guard =
        Guard(
            object : WebSocketListener() {
              override fun onMessage(webSocket: WebSocket, text: String) {
                heard++
              }

              override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                heard++
              }
            })
    val socket = socket { cut++ }
    guard.onMessage(socket, "42[1]")
    guard.onMessage(socket, ByteString.of(1, 2))
    guard.onMessage(socket, "[".repeat(100))
    afterTheLibrary()
    assertEquals(2 to 1, heard to cut)
  }

  private fun socket(onCancel: () -> Unit) =
      object : WebSocket {
        override fun request(): Request = throw UnsupportedOperationException()

        override fun queueSize() = 0L

        override fun send(text: String) = false

        override fun send(bytes: ByteString) = false

        override fun close(code: Int, reason: String?) = false

        override fun cancel() = onCancel()
      }

  /** The guard hands a message to the library's thread. */
  private fun afterTheLibrary() {
    val done = CountDownLatch(1)
    EventThread.exec(done::countDown)
    assertTrue(done.await(5, TimeUnit.SECONDS))
  }

  @Test
  fun aSoundLargerThanTheAppTakesEndsTheConnection() {
    var cut = 0
    var heard = 0
    val guard =
        Guard(
            object : WebSocketListener() {
              override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                heard++
              }
            },
            soundLimit = 2)
    val socket = socket { cut++ }
    guard.onMessage(socket, ByteString.of(1, 2))
    guard.onMessage(socket, ByteString.of(1, 2, 3))
    afterTheLibrary()
    assertEquals(1 to 1, heard to cut)
  }

  @Test
  fun whatTheLibraryThrowsEndsTheConnection() {
    var cut = 0
    val thrown = listOf(NullPointerException(), OutOfMemoryError(), StackOverflowError())
    for (error in thrown) {
      val guard =
          Guard(
              object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) = throw error
              })
      guard.onMessage(socket { cut++ }, "42")
    }
    afterTheLibrary()
    assertEquals(thrown.size, cut)
  }
}
