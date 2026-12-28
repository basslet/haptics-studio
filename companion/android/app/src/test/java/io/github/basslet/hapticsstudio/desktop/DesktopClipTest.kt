/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.desktop.DesktopRig.Companion.audio
import io.github.basslet.hapticsstudio.desktop.DesktopRig.Companion.project
import io.github.basslet.hapticsstudio.desktop.DesktopRig.Companion.reply
import io.github.basslet.hapticsstudio.desktop.DesktopRig.Companion.sound
import io.github.basslet.hapticsstudio.playback.Rig
import io.github.basslet.hapticsstudio.units.Command
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every row of the message table, and when a clip can be pressed. */
class DesktopClipTest {
  private val rig = DesktopRig()
  private val desktop = rig.desktop
  private val project = desktop.project

  private fun asks(id: String) = listOf("get_clip $id")

  @Test
  fun theProjectArrivesWithItsGroups() {
    desktop.connect(STUDIO)
    rig.emit("auth_granted")
    rig.emit("current_project", reply("project"))
    assertEquals("Test desktop", project.project.value?.name)
    assertEquals(
        listOf("with-sound", "without-sound", "without-haptics", "trimmed", "short", "long"),
        project.project.value?.clips?.map { it.clipId })
    assertEquals(listOf("Cases", "Lengths"), project.project.value?.groups?.map { it.name })
    assertEquals("with-sound", project.openId.value)
  }

  @Test
  fun theOpenClipAndItsNeighboursComeFirst() {
    rig.connect("a", "b", "c", "d", "e", current = "c")
    assertEquals(
        listOf("current_project") + asks("c") + asks("d") + asks("b"), rig.link.take())
    rig.answerHaptics("c")
    assertEquals(asks("a") + "get_audio c", rig.link.take())
  }

  @Test
  fun aClipCanBePressedOnlyWithItsHapticsAndItsSound() {
    rig.connect("a")
    rig.answerHaptics("a")
    assertNull(rig.clips["a"])
    rig.answerSound("a")
    val clip = rig.clips.getValue("a")
    assertEquals("Name a", clip.name)
    assertEquals(1000, clip.shape.lengthMs)
    assertEquals(1, clip.shape.emphasis.size)
    assertEquals(sound().toList(), File(clip.sound!!.path).readBytes().toList())
    assertFalse(clip.sound!!.inAssets)
    assertEquals(listOf(clip), rig.changed)
    assertNull(project.lastChange.value)
  }

  @Test
  fun aClipWithoutSoundAndOneWithoutHaptics() {
    rig.connect("a", "b")
    rig.answer("a", sound = null)
    assertNull(rig.clips["a"]?.sound)
    assertEquals(1000, rig.clips["a"]?.shape?.lengthMs)
    rig.emit("get_clip", reply("clipWithoutHaptics", "clipId" to "b"))
    assertEquals(0, rig.clips["b"]?.shape?.lengthMs)
    // Its other reply changes nothing.
    rig.emit("get_audio_binary", reply("soundNone", "clipId" to "b"))
    assertEquals(listOf("a", "b"), rig.changed.map { it.id })
  }

  @Test
  fun aTrimmedClipCutsItsSound() {
    rig.connect("trimmed")
    rig.emit("get_clip", reply("clipTrimmed"))
    rig.emit("get_audio_binary", audio("trimmed", sound()))
    assertEquals(1.0, rig.clips["trimmed"]?.trimAt)
    assertEquals(1000, rig.clips["trimmed"]?.shape?.lengthMs)
  }

  @Test
  fun aClipIsAskedForOnceAndAgainOnlyWhenItNeverComes() {
    rig.connect("a")
    assertEquals(listOf("current_project") + asks("a"), rig.link.take())
    rig.emit("current_project", project(listOf("a")))
    assertEquals(emptyList<String>(), rig.link.take())
    rig.advance(Timing.REPLY_MS)
    assertEquals(asks("a"), rig.link.take())
    rig.advance(10 * Timing.REPLY_MS)
    assertEquals(asks("a"), rig.link.take())
    assertNull(rig.clips["a"])
  }

  @Test
  fun anEditReplacesHapticsAndSoundTogether() {
    rig.connect("short")
    rig.answer("short")
    val old = rig.clips.getValue("short")
    rig.link.take()
    rig.advance(1000)
    rig.update("short", clip = "update", sound = sound(2))
    // The haptics came with the message.
    assertEquals(listOf("get_audio short"), rig.link.take())
    assertEquals(old, rig.clips["short"])
    assertNull(project.lastChange.value)
    rig.answerSound("short", sound(2))
    val new = rig.clips.getValue("short")
    assertEquals(50, new.shape.lengthMs)
    assertNotEquals(old.sound, new.sound)
    assertEquals(listOf(File(new.sound!!.path).name), rig.cachedFiles)
    assertEquals(Change("short", "Name short", 1000), project.lastChange.value)
  }

  @Test
  fun anEditOfTheSoundAloneReplacesTheClipAndAnUnchangedOneDoesNot() {
    rig.connect("a")
    rig.answer("a")
    val old = rig.clips.getValue("a")
    rig.update("a")
    rig.answerHaptics("a")
    // A moved marker: the desktop announces it, and nothing that plays differs.
    assertEquals(old, rig.clips["a"])
    assertNull(project.lastChange.value)
    rig.update("a", sound = sound(2))
    rig.answer("a", sound = sound(2))
    assertNotEquals(old.sound, rig.clips["a"]?.sound)
    assertEquals(old.shape, rig.clips["a"]?.shape)
    assertEquals("a", project.lastChange.value?.clipId)
  }

  @Test
  fun anEditOfTheHapticsAloneAsksForNoSound() {
    rig.connect("a")
    rig.answer("a")
    val old = rig.clips.getValue("a")
    rig.link.take()
    rig.update("a", clip = "update")
    assertEquals(emptyList<String>(), rig.link.take())
    assertEquals(50, rig.clips["a"]?.shape?.lengthMs)
    assertEquals(old.sound, rig.clips["a"]?.sound)
    assertEquals("a", project.lastChange.value?.clipId)
  }

  @Test
  fun anEditWhileTheClipIsOnItsWayBringsItsHaptics() {
    rig.connect("a")
    rig.link.take()
    rig.update("a", clip = "update")
    assertEquals(listOf("get_audio a"), rig.link.take())
    rig.answerSound("a")
    assertEquals(50, rig.clips["a"]?.shape?.lengthMs)
  }

  @Test
  fun aClipThatChangesAgainWhileItsSoundIsOnItsWayIsAskedForAtOnce() {
    rig.connect("a")
    rig.update("a", clip = "update")
    // The answer to the first request; the edit has brought more by now.
    rig.answerHaptics("a")
    rig.link.take()
    rig.emit("current_project", project(listOf("a"), lastUpdate = mapOf("a" to 5L)))
    assertEquals(asks("a"), rig.link.take())
  }

  @Test
  fun anEditEndsTheRunningPlayAsItBegan() {
    val phone = Rig()
    project.onClip = phone.player::update
    rig.connect("a")
    rig.answer("a")
    phone.player.open(rig.clips.getValue("a"))
    phone.player.perform(Command.START, repeats = true)
    phone.take()
    rig.update("a", sound = sound(2))
    rig.answer("a", sound = sound(2))
    assertFalse(phone.take().any { "stop" in it })
    phone.player.perform(Command.START, repeats = true)
    val path = rig.clips.getValue("a").sound!!.path
    assertTrue("sound play $path every 1000" in phone.take())
  }

  @Test
  fun afterAReconnectOnlyWhatChangedIsFetchedAgain() {
    rig.connect("a", "b")
    rig.answer("a")
    rig.answer("b")
    rig.close()
    desktop.wake()
    rig.emit("auth_granted")
    rig.emit("current_project", project(listOf("a", "b"), lastUpdate = mapOf("b" to 2L)))
    assertEquals(listOf("current_project") + asks("b"), rig.link.take())
    assertNotNull(rig.clips["b"])
    assertNull(project.lastChange.value)
  }

  @Test
  fun aClipGivenUpIsAskedForAgainAfterAReconnect() {
    rig.connect("a")
    rig.advance(10 * Timing.REPLY_MS)
    rig.close()
    desktop.wake()
    rig.emit("auth_granted")
    rig.emit("current_project", project(listOf("a")))
    assertEquals(listOf("current_project") + asks("a"), rig.link.take())
  }

  @Test
  fun deletedClipsAndOtherProjectsLeaveNothing() {
    rig.connect("a", "b")
    rig.answer("a")
    rig.answer("b")
    rig.emit("current_project", project(listOf("b")))
    assertEquals(setOf("b"), rig.clips.keys)
    assertEquals(1, rig.cachedFiles.size)
    rig.emit("current_project", project(listOf("c"), id = "another"))
    assertTrue(rig.clips.isEmpty())
    assertEquals(emptyList<String>(), rig.cachedFiles)
    rig.emit("project_close", JSONObject())
    assertNull(project.project.value)
    assertNull(project.openId.value)
    assertEquals(ConnectionState.Connected(STUDIO), rig.state)
  }

  @Test
  fun followsTheDesktopAndPicksOnIt() {
    rig.connect("a", "b", "c")
    rig.link.take()
    rig.emit("current_clip", reply("currentClip", "currentClipId" to "c"))
    assertEquals("c", project.openId.value)
    desktop.pick("b")
    assertEquals("b", project.openId.value)
    assertEquals("set_current_clip b", rig.link.take().last())
  }

  @Test
  fun quickPicksDoNotJumpBackWhenTheyComeBack() {
    rig.connect("a", "b", "c", "d")
    desktop.pick("b")
    desktop.pick("c")
    desktop.pick("d")
    for ((reported, open) in listOf("b" to "d", "c" to "d", "d" to "d", "a" to "a")) {
      rig.emit("current_clip", reply("currentClip", "currentClipId" to reported))
      assertEquals(open, project.openId.value)
    }
  }

  @Test
  fun aPickThatNeverComesBackIsForgotten() {
    rig.connect("a", "b")
    desktop.pick("b")
    rig.advance(Timing.PICK_MS)
    rig.emit("current_clip", reply("currentClip", "currentClipId" to "a"))
    assertEquals("a", project.openId.value)
  }

  @Test
  fun theDesktopsTestPatternIsPassedOn() {
    var buzzes = 0
    desktop.onTestPattern = { buzzes++ }
    rig.connect("a")
    rig.emit("play_test_pattern", JSONObject())
    assertEquals(1, buzzes)
  }

  @Test
  fun repliesForOtherAppsAreIgnored() {
    rig.connect("a")
    rig.emit("get_ahap", JSONObject().put("clipId", "a"))
    rig.emit("get_android", JSONObject().put("clipId", "a"))
    rig.emit("get_audio", JSONObject().put("clipId", "a").put("audio", "data:audio/wav;base64,"))
    rig.emit("metadata", JSONObject().put("version", "1"))
    assertTrue(rig.clips.isEmpty())
  }

  @Test
  fun anOlderDesktopIsNotWaitedForEver() {
    rig.connect("a", "empty", older = true)
    assertEquals(listOf("current_project", "get_clip a", "get_clip empty"), rig.link.take())
    rig.emit("get_clip", reply("clip", "clipId" to "a", "audio" to JSONObject("{\"exists\":true}")))
    assertEquals(listOf("get_audio a"), rig.link.take())
    rig.answerSound("a", null)
    assertEquals(1000, rig.clips["a"]?.shape?.lengthMs)
    // What it says for a clip without haptics names no clip.
    rig.emit("get_clip", reply("olderClipEmpty"))
    rig.advance(Timing.TRIES * Timing.REPLY_MS)
    assertEquals(0, rig.clips["empty"]?.shape?.lengthMs)
    rig.link.take()
    rig.advance(600_000)
    assertEquals(emptyList<String>(), rig.link.take())
  }
}
