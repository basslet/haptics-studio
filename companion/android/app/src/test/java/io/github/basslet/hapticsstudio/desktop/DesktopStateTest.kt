/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.desktop.ConnectionState as State
import io.github.basslet.hapticsstudio.desktop.DesktopRig.Companion.project
import io.github.basslet.hapticsstudio.desktop.DesktopRig.Companion.reply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every state of the connection, with a recorded socket. */
class DesktopStateTest {
  private val rig = DesktopRig()
  private val desktop = rig.desktop

  @Test
  fun looksAndListsWhatItFinds() {
    assertEquals(State.Idle, rig.state)
    desktop.look()
    assertEquals(State.Looking(emptyList()), rig.state)
    assertTrue(rig.isLooking)
    rig.onFound?.invoke(STUDIO)
    rig.onFound?.invoke(STUDIO.copy(port = 1))
    assertEquals(State.Looking(listOf(STUDIO.copy(port = 1))), rig.state)
    desktop.stopLooking()
    assertEquals(State.Idle, rig.state)
    assertFalse(rig.isLooking)
  }

  @Test
  fun pairsWithACodeAfterAWrongOne() {
    desktop.look()
    desktop.connect(STUDIO)
    assertEquals(State.Connecting(STUDIO), rig.state)
    assertFalse(rig.isLooking)
    assertTrue(rig.link.isOpen)
    rig.emit("auth_required")
    assertEquals(State.CodeAsked(STUDIO), rig.state)
    // A person types: no timeout.
    rig.advance(600_000)
    assertEquals(State.CodeAsked(STUDIO), rig.state)
    desktop.sendCode("0000")
    rig.emit("auth_request", reply("authError"))
    assertEquals(State.CodeWrong(STUDIO), rig.state)
    desktop.sendCode("1111")
    // So that a second wrong code is seen.
    assertEquals(State.CodeAsked(STUDIO), rig.state)
    rig.emit("auth_request", reply("authError"))
    assertEquals(State.CodeWrong(STUDIO), rig.state)
    desktop.sendCode("1234")
    rig.emit("auth_request", reply("authOk"))
    assertEquals(State.Connected(STUDIO), rig.state)
    assertEquals(
        listOf("auth_request 0000", "auth_request 1111", "auth_request 1234", "current_project"),
        rig.link.take())
  }

  @Test
  fun aKnownPhoneNeedsNoCodeAndAsksForTheProjectUntilItComes() {
    desktop.connect(STUDIO)
    rig.emit("auth_granted")
    assertEquals(State.Connected(STUDIO), rig.state)
    assertEquals(listOf("current_project"), rig.link.take())
    rig.advance(Timing.REPLY_MS)
    assertEquals(listOf("current_project"), rig.link.take())
    rig.emit("current_project", project(emptyList()))
    rig.advance(10 * Timing.REPLY_MS)
    assertEquals(emptyList<String>(), rig.link.take())
  }

  @Test
  fun anOlderDesktopIsNamed() {
    rig.connect("a", older = true)
    assertEquals(State.Older(STUDIO), rig.state)
  }

  @Test
  fun nobodyAnsweringIsUnreachableAndIsNotTriedAgain() {
    desktop.connect(STUDIO)
    rig.advance(Timing.CONNECT_MS)
    assertEquals(State.Unreachable(STUDIO), rig.state)
    rig.advance(600_000)
    assertEquals(1, rig.links.size)
    assertFalse(rig.link.isOpen)
  }

  @Test
  fun aSystemThatKeepsTheAppOffTheNetworkIsRefused() {
    rig.isRefused = true
    desktop.connect(STUDIO)
    rig.close()
    assertEquals(State.Refused(STUDIO), rig.state)
    // Back from the settings.
    desktop.wake()
    assertEquals(State.Connecting(STUDIO), rig.state)
    assertEquals(2, rig.links.size)
  }

  @Test
  fun aLostConnectionKeepsTheClipsAndIsTriedWithGrowingPauses() {
    rig.connect("a")
    rig.answer("a")
    rig.close()
    assertEquals(State.Lost(STUDIO), rig.state)
    assertTrue("a" in rig.clips)
    val pauses = mutableListOf<Int>()
    var waited = 0
    var count = rig.links.size
    while (pauses.size < 7) {
      rig.advance(500)
      waited += 500
      if (rig.links.size > count) {
        pauses.add(waited)
        rig.close()
        count = rig.links.size
        waited = 0
        assertEquals(State.Lost(STUDIO), rig.state)
      }
    }
    assertEquals(listOf(1000, 2000, 4000, 8000, 16000, 30000, 30000), pauses)
  }

  @Test
  fun itTriesAtOnceWhenItWakesAndTheNewConnectionCounts() {
    rig.connect("a")
    rig.close()
    desktop.wake()
    assertEquals(2, rig.links.size)
    assertEquals(State.Lost(STUDIO), rig.state)
    rig.emit("auth_granted")
    assertEquals(State.Connected(STUDIO), rig.state)
    rig.advance(600_000)
    assertEquals(2, rig.links.size)
  }

  @Test
  fun itKeepsTryingWhenTheLineDropsWhileTheCodeIsAskedAgain() {
    rig.connect("a")
    rig.close()
    desktop.wake()
    rig.emit("auth_required")
    assertEquals(State.CodeAsked(STUDIO), rig.state)
    rig.close()
    assertEquals(State.Lost(STUDIO), rig.state)
    rig.advance(Timing.LONGEST_RETRY_MS)
    assertTrue(rig.links.size > 2)
  }

  @Test
  fun disconnectRemovesTheClipsAndStopsTrying() {
    rig.connect("a")
    rig.answer("a")
    assertEquals(1, rig.cachedFiles.size)
    rig.close()
    desktop.disconnect()
    assertEquals(State.Disconnected(STUDIO), rig.state)
    assertTrue(rig.clips.isEmpty())
    assertNull(desktop.project.project.value)
    assertEquals(emptyList<String>(), rig.cachedFiles)
    desktop.wake()
    rig.advance(600_000)
    assertEquals(1, rig.links.size)
  }

  @Test
  fun anotherComputerStartsWithoutTheClipsOfTheLast() {
    rig.connect("a")
    rig.answer("a")
    desktop.connect(Computer("other", "other", 9999))
    assertTrue(rig.clips.isEmpty())
    assertNull(desktop.project.project.value)
  }

  @Test
  fun aConnectionGivenUpIsNotListenedTo() {
    rig.connect("a")
    val old = rig.link
    desktop.connect(STUDIO)
    old.onEvent?.invoke(LinkEvent.Closed)
    assertEquals(State.Connecting(STUDIO), rig.state)
  }

  @Test
  fun lookingDoesNotEndAConnection() {
    rig.connect("a")
    desktop.look()
    assertEquals(State.Connected(STUDIO), rig.state)
  }

  @Test
  fun aTypedAddressConnectsOrIsRejected() {
    assertNull(desktop.connect("192.168.1.20:19130"))
    assertEquals(
        State.Connecting(Computer("192.168.1.20", "192.168.1.20", 19130)), rig.state)
    assertEquals(AddressError.FORM, desktop.connect("http://studio"))
    assertEquals(1, rig.links.size)
  }
}
