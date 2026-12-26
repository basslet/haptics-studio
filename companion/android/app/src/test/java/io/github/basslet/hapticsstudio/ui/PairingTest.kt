/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.desktop.ClipLoading
import io.github.basslet.hapticsstudio.desktop.Computer
import io.github.basslet.hapticsstudio.desktop.DesktopRig
import io.github.basslet.hapticsstudio.desktop.STUDIO
import io.github.basslet.hapticsstudio.desktop.Timing
import io.github.basslet.hapticsstudio.playback.clip
import io.github.basslet.hapticsstudio.units.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The desktop joined to Play: a recorded socket, motor and sound, and clocks the test moves. */
class PairingTest {
  private val kept = mutableMapOf<String, Any>()
  private val rig = DesktopRig(kept = kept)
  private val table = Table(three())
  private val model = table.model
  private val said = mutableListOf<Said>()
  private val pairing = Pairing(rig.desktop, model, table.rig::after) { said.add(it) }

  /** As the app does after each change. */
  private fun show() = pairing.show()

  private fun connect(vararg ids: String, current: String? = null, older: Boolean = false) {
    rig.connect(*ids, current = current, older = older)
    show()
  }

  private fun answer(vararg ids: String) {
    rig.answer(*ids)
    show()
  }

  private fun line(afterMs: Long = 0) =
      model.lengthLine(TextCases, model.player.hasSound.value, false, ageAtMs = afterMs)

  private val ids
    get() = model.clips.map { it.id }

  @Test
  fun theProjectTakesTheDemosPlaceUnderItsHeadings() {
    connect("x", "y", current = "y")
    assertEquals(listOf("Cases"), model.sections.map { it.title })
    assertEquals(listOf("x", "y"), ids)
    assertEquals("Name y", model.clip?.name)
    assertEquals("Test desktop", model.project)
    assertEquals("studio", model.desk.computer)
    assertTrue(model.desk.isLive)
    assertTrue(model.desk.isPaired)
  }

  @Test
  fun aClipStillLoadingSaysSoAndCannotBePressed() {
    connect("x")
    assertEquals("loading", line())
    table.press()
    assertEquals(emptyList<String>(), table.rig.take().filter { "play" in it })
    answer("x")
    assertTrue(line(), line().endsWith(" ms") || line().endsWith(" s"))
  }

  @Test
  fun aClipOpenedOnTheDesktopStopsThePlayAndOpens() {
    connect("x", "y", current = "x")
    answer("x", "y")
    model.mode = Mode.LOOP
    table.press()
    assertEquals(Trigger.PLAY, model.playing)
    rig.emit("current_clip", org.json.JSONObject().put("currentClipId", "y"))
    show()
    assertEquals("y", model.clip?.id)
    assertNull(model.playing)
  }

  /** A project's clip may have the id of a lesson's. */
  @Test
  fun anEditOnTheComputerDoesNotTakeTheLessonsPlace() {
    connect("strong")
    answer("strong")
    model.library = listOf(clip("strong", 1500, sound = null), clip("subtle", 1500, sound = null))
    model.tab = Tab.LEARN
    model.learnPath = listOf(LearnRoute.Step(Lesson.BASICS, 1))
    table.rig.prepared.clear()
    rig.update("strong", clip = "clipTrimmed")
    rig.answerSound("strong")
    rig.emit("get_android", DesktopRig.reply("android", "clipId" to "strong"))
    rig.emit("get_android", DesktopRig.reply("androidPlain", "clipId" to "strong"))
    assertEquals(emptyList<String>(), table.rig.prepared.toList())
    model.tab = Tab.PLAY
    assertTrue("Play has the edit", table.rig.prepared.any { it.startsWith("motor ") })
  }

  @Test
  fun aPickHereGoesToTheDesktopAndDoesNotJumpBack() {
    connect("x", "y", current = "x")
    rig.link.take()
    model.step(1)
    assertTrue("set_current_clip y" in rig.link.take())
    show()
    assertEquals("y", model.clip?.id)
  }

  @Test
  fun anOpenClipDeletedOnTheDesktopLeavesOneThatExists() {
    connect("x", "y", current = "y")
    rig.emit("current_project", DesktopRig.project(listOf("x", "z"), current = "y"))
    show()
    assertEquals("x", model.clip?.id)
    model.step(1)
    assertEquals("z", model.clip?.id)
  }

  @Test
  fun anEditDuringAPlayLetsItEndAsItBegan() {
    connect("x")
    answer("x")
    model.mode = Mode.LOOP
    table.press()
    table.rig.take()
    rig.update("x", clip = "clipTrimmed")
    rig.answerSound("x")
    rig.emit("get_android", DesktopRig.reply("androidPlain", "clipId" to "x"))
    rig.emit("get_android", DesktopRig.reply("android", "clipId" to "x"))
    show()
    assertEquals(Trigger.PLAY, model.playing)
    assertTrue(table.rig.take().none { "stop" in it })
  }

  @Test
  fun disconnectBringsTheDemosBack() {
    connect("x")
    rig.desktop.disconnect()
    show()
    assertEquals(listOf("a", "b", "c"), ids)
    assertNull(model.project)
    assertNull(model.desk.computer)
    assertTrue(model.desk.isPaired)
  }

  @Test
  fun aProjectWithoutClipsIsAStateOfItsOwn() {
    connect()
    assertTrue(model.desk.isEmptyProject)
    assertNull(model.clip)
  }

  @Test
  fun aShortLossIsOnlyTryingAgainAndALongOneIsSaidOnce() {
    connect("x")
    answer("x")
    said.clear()
    rig.close()
    show()
    assertNull(model.desk.note)
    assertTrue(line(), line().endsWith(", trying again"))
    assertEquals(emptyList<Said>(), said)
    table.rig.advance(Timing.LOST_NOTE_MS.toLong())
    assertEquals(Desk.Note.LOST, model.desk.note)
    show()
    assertEquals(listOf<Said>(Said.Note(Desk.Note.LOST)), said)
    assertEquals(listOf("x"), ids)
  }

  private val noProject
    get() = org.json.JSONObject().put("clips", org.json.JSONArray()).put("protocol", 2)

  @Test
  fun aDesktopWithoutAProjectIsNamedAndTheDemosPlay() {
    connect("x")
    rig.emit("current_project", noProject)
    show()
    assertEquals(Desk.Note.NO_PROJECT, model.desk.note)
    assertEquals(listOf("a", "b", "c"), ids)
    assertTrue(!model.desk.isEmptyProject)
    connect("y")
    assertNull(model.desk.note)
    rig.emit("project_close")
    show()
    assertEquals(Desk.Note.NO_PROJECT, model.desk.note)
  }

  private fun emit(event: String, payload: Any? = null) {
    rig.emit(event, payload)
    show()
  }

  private fun lose() {
    rig.close()
    show()
    table.rig.advance(Timing.LOST_NOTE_MS.toLong())
  }

  private fun comeBack(project: org.json.JSONObject) {
    rig.desktop.wake()
    emit("auth_granted")
    emit("current_project", project)
  }

  @Test
  fun theConnectionAndTheProjectAreEachSaidOnce() {
    val there = Said.Connected("studio")
    val none = Said.Note(Desk.Note.NO_PROJECT)
    val x = DesktopRig.project(listOf("x"), current = "x")
    connect("x")
    emit("project_close")
    show()
    assertEquals(listOf(there, none), said)
    emit("current_project", x)
    assertEquals(listOf(there, none), said)
    emit("project_close")
    assertEquals(listOf(there, none, none), said)
    said.clear()
    // A short loss says nothing, and so nothing again after it.
    rig.close()
    show()
    comeBack(noProject)
    assertEquals(emptyList<Said>(), said)
    lose()
    assertEquals(listOf<Said>(Said.Note(Desk.Note.UNREACHED)), said)
    said.clear()
    comeBack(noProject)
    assertEquals(listOf(there, none), said)
  }

  @Test
  fun aRefusalIsSaidAboveTheClipsAndSpoken() {
    connect("x")
    said.clear()
    rig.isRefused = true
    rig.close()
    show()
    assertEquals(Desk.Note.REFUSED, model.desk.note)
    assertEquals(listOf<Said>(Said.Note(Desk.Note.REFUSED)), said)
  }

  @Test
  fun aCodeAskedAgainIsSpokenAndSoIsEveryRefusedOne() {
    connect("x")
    rig.close()
    rig.desktop.wake()
    said.clear()
    emit("auth_required")
    repeat(2) {
      rig.desktop.sendCode("0000")
      emit("auth_request", DesktopRig.reply("authError"))
    }
    assertEquals(listOf(Said.Note(Desk.Note.CODE), Said.CodeRefused, Said.CodeRefused), said)
  }

  @Test
  fun aPickThatWasNotReportedBackBeforeTheLossIsSentAgain() {
    connect("x", "y", current = "x")
    model.step(1)
    rig.close()
    show()
    rig.link.take()
    comeBack(DesktopRig.project(listOf("x", "y"), current = "x"))
    assertTrue("set_current_clip y" in rig.links.last().take())
  }

  @Test
  fun anOlderDesktopWithoutAProjectSaysThatNoneIsOpen() {
    connect("x", older = true)
    emit("current_project", org.json.JSONObject().put("clips", org.json.JSONArray()))
    assertEquals(Desk.Note.NO_PROJECT, model.desk.note)
  }

  @Test
  fun aTapOnTheShownClipOpensItOnTheDesktopThatHasNone() {
    connect("x", "y", current = "y")
    emit("current_project", DesktopRig.project(listOf("x", "z"), current = ""))
    assertEquals("x", model.clip?.id)
    rig.link.take()
    model.open("x")
    assertTrue("set_current_clip x" in rig.link.take())
  }

  @Test
  fun aLossWithoutClipsDoesNotSayThatClipsStillPlay() {
    connect()
    lose()
    assertEquals(Desk.Note.UNREACHED, model.desk.note)
  }

  @Test
  fun aClipThatCouldNotBeLoadedSaysSo() {
    connect("x")
    model.desk = model.desk.copy(states = mapOf("x" to ClipLoading.FAILED))
    assertEquals("could not be loaded", line())
    answer("x")
    model.desk = model.desk.copy(states = mapOf("x" to ClipLoading.FAILED))
    assertTrue(line(), line().endsWith(", the change could not be loaded"))
  }

  @Test
  fun noAgeWhileTheConnectionIsLost() {
    connect("x")
    answer("x")
    rig.update("x", clip = "clipTrimmed")
    rig.answerSound("x")
    rig.emit("get_android", DesktopRig.reply("androidPlain", "clipId" to "x"))
    emit("get_android", DesktopRig.reply("android", "clipId" to "x"))
    assertTrue(line(4000), "updated" in line(4000))
    lose()
    assertTrue(line(4000), "updated" !in line(4000))
  }

  @Test
  fun aPickMadeWhileTheConnectionIsLostReachesTheDesktopLater() {
    connect("x", "y", current = "x")
    rig.close()
    show()
    model.step(1)
    rig.desktop.wake()
    rig.link.take()
    rig.emit("auth_granted")
    rig.emit("current_project", DesktopRig.project(listOf("x", "y"), current = "x"))
    show()
    assertTrue("set_current_clip y" in rig.link.take())
    assertEquals("y", model.clip?.id)
  }

  @Test
  fun aLossThatEndsInTimeIsNeverSaid() {
    connect("x")
    said.clear()
    rig.close()
    show()
    rig.desktop.wake()
    rig.emit("auth_granted")
    show()
    table.rig.advance(Timing.LOST_NOTE_MS.toLong())
    assertNull(model.desk.note)
    assertEquals(emptyList<Said>(), said)
  }

  @Test
  fun theTimeOfAnEarlierLossDoesNotCountForTheNext() {
    connect("x")
    val drop = {
      rig.close()
      show()
    }
    drop()
    table.rig.advance(Timing.LOST_NOTE_MS - 1000L)
    rig.desktop.wake()
    rig.emit("auth_granted")
    show()
    drop()
    table.rig.advance(1000)
    assertNull(model.desk.note)
  }

  @Test
  fun aChangeOfTheConnectionIsSaidOnce() {
    connect("x")
    show()
    rig.desktop.disconnect()
    show()
    show()
    assertEquals(listOf(Said.Connected("studio"), Said.Disconnected), said)
  }

  @Test
  fun aPairedPhoneThatFindsNoComputerSaysSo() {
    connect("x")
    val again = DesktopRig(kept = kept)
    val other = Table(three()).let { it to Pairing(again.desktop, it.model, it.rig::after) {} }
    again.desktop.resume()
    again.advance(Timing.CONNECT_MS)
    other.second.show()
    other.first.rig.advance(Timing.LOST_NOTE_MS.toLong())
    assertEquals(Desk.Note.UNREACHED, other.first.model.desk.note)
  }

  @Test
  fun anOlderDesktopAndACodeAskedAgainAreSaidAbovePlay() {
    connect("x", older = true)
    assertEquals(Desk.Note.OLDER, model.desk.note)
    rig.close()
    rig.desktop.wake()
    rig.emit("auth_required")
    show()
    assertEquals(Desk.Note.CODE, model.desk.note)
  }

  @Test
  fun theAgeIsOnTheLineAndNeverInTheButtonsState() {
    connect("x")
    answer("x")
    rig.update("x", clip = "clipTrimmed")
    rig.answerSound("x")
    rig.emit("get_android", DesktopRig.reply("androidPlain", "clipId" to "x"))
    rig.emit("get_android", DesktopRig.reply("android", "clipId" to "x"))
    show()
    assertTrue(line(4000), line(4000).endsWith(", updated 4 s ago"))
    assertTrue(line(150_000), line(150_000).endsWith(", updated >2 min ago"))
    val spoken =
        model.lengthLine(TextCases, true, false, ageAtMs = 150_000, spoken = true)
    assertTrue(spoken, spoken.endsWith(", updated more than 2 minutes ago"))
    val button = model.lengthLine(TextCases, true, false, counting = false)
    assertTrue(button, "updated" !in button)
  }

  @Test
  fun aPairedComputerThatLetsThePhoneInClosesTheWayIn() {
    model.tab = Tab.SETTINGS
    model.openConnection()
    assertEquals(Panel.PAIR, model.panel)
    pairing.connect.proceed()
    rig.desktop.connect(Computer("studio", "studio", 9999))
    rig.emit("auth_granted")
    show()
    assertNull(model.panel)
    assertEquals(Tab.PLAY, model.tab)
    model.openConnection()
    assertEquals(Panel.CONNECT, model.panel)
    assertEquals(STUDIO, rig.desktop.paired.value)
  }
}
