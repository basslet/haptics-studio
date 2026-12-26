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
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The order in which the pieces are asked for, and what is waited for how long. */
class DesktopFetchTest {
  private val rig = DesktopRig()
  private val desktop = rig.desktop
  private val project = desktop.project

  private fun reconnect(vararg ids: String) {
    rig.close()
    desktop.wake()
    rig.emit("auth_granted")
    rig.link.take()
    rig.emit("current_project", project(ids.toList()))
  }

  private fun sounds() = rig.link.take().filter { it.startsWith("get_audio") }

  @Test
  fun aLongSoundIsAskedForOnceAndHoldsNothingElseBack() {
    rig.connect("a", "b", "c")
    rig.answerHaptics("a")
    rig.answerHaptics("b", sound = null)
    rig.answerHaptics("c")
    assertEquals(listOf("get_audio a"), sounds())
    assertNotNull(rig.clips["b"])
    rig.advance(Timing.SOUND_MS - 1)
    assertEquals(emptyList<String>(), rig.link.take())
    rig.answerSound("a")
    assertEquals(listOf("get_audio c"), rig.link.take())
    assertNotNull(rig.clips["a"]?.sound)
  }

  @Test
  fun theSoundOfTheOpenClipDoesNotWaitForTheOtherClips() {
    rig.connect("a", "b", "c", "d", "e", "f", current = "c")
    rig.link.take()
    rig.answerHaptics("c")
    assertEquals(listOf("get_audio c"), sounds())
    rig.answerSound("c")
    assertEquals(setOf("c"), rig.clips.keys)
    // The other sounds still come after the haptics of all.
    rig.answerHaptics("b")
    assertEquals(emptyList<String>(), sounds())
  }

  @Test
  fun aSoundThatChangesWhileItIsOnItsWayIsAskedForAgain() {
    rig.connect("a")
    rig.answerHaptics("a")
    rig.link.take()
    rig.update("a", sound = sound(2))
    rig.answerHaptics("a", sound = sound(2))
    // Still the answer to the first request.
    rig.answerSound("a", sound(1))
    assertNull(rig.clips["a"])
    assertEquals(listOf("get_android a", "get_android a plain", "get_audio a"), rig.link.take())
    rig.answerSound("a", sound(2))
    val path = rig.clips.getValue("a").sound!!.path
    assertEquals(sound(2).toList(), File(path).readBytes().toList())
  }

  @Test
  fun aSoundThatEndsTheConnectionGoesBehindTheOthersAndIsGivenUpInTheEnd() {
    rig.connect("a", "b")
    rig.answerHaptics("a")
    rig.answerHaptics("b")
    assertEquals(listOf("get_audio a"), sounds())

    reconnect("a", "b")
    rig.answerHaptics("a")
    assertEquals(emptyList<String>(), sounds())
    rig.answerHaptics("b")
    assertEquals(listOf("get_audio b"), sounds())
    rig.answerSound("b")
    assertEquals(ClipLoading.LOADED, project.loading("b"))
    repeat(Timing.TRIES - 1) {
      assertEquals(listOf("get_audio a"), sounds())
      reconnect("a", "b")
      rig.answerHaptics("a")
    }
    // Asked again and again, it would keep the connection from staying up.
    assertEquals(emptyList<String>(), sounds())
    assertEquals(ClipLoading.FAILED, project.loading("a"))
    assertNotNull(rig.clips["a"]?.waveform)

    // Another sound has its own tries.
    rig.update("a", sound = sound(2))
    rig.answerHaptics("a", sound = sound(2))
    assertEquals(listOf("get_audio a"), sounds())
    rig.answerSound("a", sound(2))
    assertEquals(ClipLoading.LOADED, project.loading("a"))
  }

  @Test
  fun aSoundThatArrivesHasAllItsTriesAgain() {
    // An older desktop names no version, so every sound of the clip looks the same.
    fun projectOf(edit: Int) = project(listOf("a"), lastUpdate = mapOf("a" to edit * 10L), older = true)
    fun answer() {
      val audio = JSONObject().put("exists", true)
      rig.emit("get_clip", reply("clip", "clipId" to "a", "audio" to audio))
      rig.emit("get_android", reply("olderAndroid", "clipId" to "a"))
    }
    rig.connect("a", older = true)
    for (edit in 1..Timing.TRIES + 1) {
      rig.emit("current_project", projectOf(edit))
      answer()
      assertEquals("edit $edit", listOf("get_audio a"), sounds())
      rig.close()
      desktop.wake()
      rig.emit("auth_granted")
      rig.emit("current_project", projectOf(edit))
      answer()
      rig.answerSound("a")
      assertEquals("edit $edit", ClipLoading.LOADED, project.loading("a"))
      rig.link.take()
    }
  }

  @Test
  fun whatWaitsBehindASoundIsNotGivenUp() {
    rig.connect("a", "b")
    rig.answerHaptics("a")
    rig.answerHaptics("b")
    rig.update("b", clip = "update")
    rig.link.take()
    rig.advance(Timing.SOUND_MS - 1)
    assertEquals(emptyList<String>(), rig.link.take())
    assertEquals(ClipLoading.LOADING, project.loading("b"))
    rig.answerSound("a")
    rig.emit("get_android", reply("android50", "clipId" to "b"))
    rig.emit("get_android", reply("android50plain", "clipId" to "b"))
    rig.answerSound("b")
    assertEquals(50, rig.clips["b"]?.shape?.lengthMs)
  }

  /** The wait of a rendering began before the sound of a newly picked clip was asked for. */
  @Test
  fun aWaitThatBeganBeforeASoundIsNotCountedWhileTheSoundComes() {
    rig.connect("a", "b")
    rig.emit("get_clip", reply("clip", "clipId" to "b", "audio" to DesktopRig.file(sound())))
    rig.advance(Timing.REPLY_MS - 1)
    rig.answerHaptics("a")
    rig.link.take()
    rig.advance(1)
    assertEquals(emptyList<String>(), rig.link.take())
  }

  @Test
  fun aSoundThatNeverComesLeavesTheHapticsAndIsNamed() {
    rig.connect("a")
    rig.answerHaptics("a")
    rig.link.take()
    rig.advance(Timing.TRIES * Timing.SOUND_MS)
    assertEquals(listOf("get_audio a", "get_audio a"), rig.link.take())
    assertNotNull(rig.clips["a"]?.waveform)
    assertNull(rig.clips["a"]?.sound)
    assertEquals(ClipLoading.FAILED, project.loading("a"))
  }

  @Test
  fun whatIsLoadedCanBeToldApart() {
    rig.connect("a", "b", "c")
    rig.answerHaptics("a")
    rig.answerHaptics("b", sound = null)
    rig.answerHaptics("c")
    rig.answerSound("a")
    assertEquals(ClipLoading.LOADED, project.loading("a"))
    assertEquals(ClipLoading.NO_SOUND, project.loading("b"))
    assertEquals(ClipLoading.LOADING, project.loading("c"))
  }

  @Test
  fun aRepeatedPieceDoesNotPostponeAMissingOne() {
    rig.connect("a")
    rig.emit("get_android", reply("android", "clipId" to "a"))
    rig.link.take()
    rig.advance(Timing.REPLY_MS - 1000)
    rig.emit("get_android", reply("android", "clipId" to "a"))
    rig.advance(1000)
    assertEquals(listOf("get_clip a", "get_android a plain"), rig.link.take())
  }

  @Test
  fun announcedEditsAndPicksStayWithinAFewClipsAtOnce() {
    val ids = Array(60) { "clip-$it" }
    rig.connect(*ids)
    ids.drop(3).take(30).forEach { rig.update(it) }
    ids.takeLast(20).forEach { desktop.pick(it) }
    val asked = rig.link.take().filter { it.startsWith("get_") }.map { it.split(" ")[1] }
    assertEquals(Timing.CLIPS_AT_ONCE + 1, asked.toSet().size)
  }

  @Test
  fun aChoiceMadeWhileAPickIsOnItsWayIsFollowedWhenNoEchoComes() {
    rig.connect("a", "b", "c", "d")
    // Deleted on the desktop a moment ago: no echo comes.
    desktop.pick("b")
    rig.emit("current_clip", reply("currentClip", "currentClipId" to "c"))
    assertEquals("b", project.openId.value)
    rig.advance(Timing.PICK_MS)
    assertEquals("c", project.openId.value)
    // The last choice counts, also when only the second of two picks came back.
    desktop.pick("a")
    desktop.pick("b")
    for (id in listOf("b", "d")) {
      rig.emit("current_clip", reply("currentClip", "currentClipId" to id))
    }
    rig.advance(Timing.PICK_MS)
    assertEquals("d", project.openId.value)
  }

  @Test
  fun aPassedOverChoiceIsForgottenOnceThePickIsBack() {
    rig.connect("a", "b", "c")
    desktop.pick("b")
    rig.emit("current_clip", reply("currentClip", "currentClipId" to "c"))
    rig.emit("current_clip", reply("currentClip", "currentClipId" to "b"))
    rig.advance(Timing.PICK_MS)
    assertEquals("b", project.openId.value)
  }

  @Test
  fun aDesktopThatWasUpdatedIsFetchedAgain() {
    rig.connect("a", older = true)
    rig.answer("a")
    assertNotNull(rig.clips["a"])
    reconnect("a")
    assertFalse("a" in rig.clips)
    assertEquals(
        listOf("get_clip a", "get_android a", "get_android a plain"), rig.link.take())
  }

  @Test
  fun aClipRemovedFromTheProjectIsNoLongerFailed() {
    rig.connect("a", "b")
    rig.answerHaptics("a")
    rig.answerSound("a", null)
    assertEquals(setOf("a"), project.failed.value)
    rig.emit("current_project", project(listOf("b")))
    assertTrue(project.failed.value.isEmpty())
  }
}
