/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.desktop.ConnectionState as State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A computer is called what the desktop says it is called, once the project arrives. */
class DesktopNameTest {
  private val kept = mutableMapOf<String, Any>()
  private val typed = Computer("192.168.1.20", "192.168.1.20", 9999)
  private val named = typed.copy(name = "studio.local")

  /** Connected to [computer], whose project says it is called [hostname]. */
  private fun connected(computer: Computer, hostname: Any?): DesktopRig {
    val rig = DesktopRig(kept = kept)
    rig.desktop.connect(computer)
    rig.emit("auth_granted")
    rig.hears(hostname)
    return rig
  }

  private fun DesktopRig.hears(hostname: Any?) {
    val project = DesktopRig.project(listOf("a"))
    if (hostname != null) project.put("hostname", hostname)
    emit("current_project", project)
  }

  @Test
  fun aTypedComputerTakesTheNameAndKeepsItForTheNextStart() {
    val rig = connected(typed, "studio.local")
    assertEquals(State.Connected(named), rig.state)
    assertEquals(named, rig.desktop.paired.value)
    assertEquals(named, DesktopRig(kept = kept).desktop.paired.value)
  }

  @Test
  fun theNameTheDesktopSaysWinsOverOneAlreadyKnown() {
    val found = Computer("Studio", "192.168.1.20", 9999)
    val rig = connected(found, "other.local")
    assertEquals(found.copy(name = "other.local"), rig.desktop.paired.value)
  }

  @Test
  fun itIsStillTriedAgainWhenTheConnectionDrops() {
    val rig = connected(typed, "studio.local")
    rig.close()
    assertEquals(State.Lost(named), rig.state)
    rig.advance(Timing.FIRST_RETRY_MS)
    assertEquals(2, rig.links.size)
    assertTrue(rig.link.isOpen)
  }

  @Test
  fun typingItsAddressAgainMeansThePairedComputer() {
    val rig = connected(typed, "studio.local")
    rig.desktop.disconnect()
    rig.desktop.connect(typed.host)
    assertEquals(State.Connecting(named), rig.state)
    rig.close()
    assertEquals("as the paired one is", State.Lost(named), rig.state)
  }

  @Test
  fun theSameHostWithAnotherPortIsAnotherComputer() {
    val rig = connected(typed, "studio.local")
    rig.desktop.disconnect()
    rig.desktop.connect("${typed.host}:19130")
    assertEquals(State.Connecting(Computer(typed.host, typed.host, 19130)), rig.state)
  }

  @Test
  fun withoutAUsableNameNothingChanges() {
    for (hostname in listOf(null, "", "a".repeat(Limits.TEXT + 1), 7)) {
      kept.clear()
      val rig = connected(typed, hostname)
      assertEquals("$hostname", State.Connected(typed), rig.state)
      assertEquals("$hostname", typed, rig.desktop.paired.value)
    }
  }
}
