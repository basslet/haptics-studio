/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.desktop.ConnectionState as State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the phone remembers of the computer it was paired with. */
class DesktopPairedTest {
  private val kept = mutableMapOf<String, Any>()
  private val studio = Computer("studio", "192.168.1.20", 19130)

  /** A start of the app over what is kept. */
  private fun start() = DesktopRig(kept = kept).also { it.desktop.resume() }

  private fun paired(): DesktopRig {
    val rig = start()
    rig.desktop.connect(studio)
    rig.emit("auth_granted")
    return rig
  }

  @Test
  fun aPhoneNeverPairedTouchesNoNetwork() {
    val rig = start()
    assertEquals(State.Idle, rig.state)
    assertTrue(rig.links.isEmpty())
    assertNull(rig.desktop.paired.value)
  }

  @Test
  fun onlyBeingLetInPairsAndOnlyNameAndAddressAreKept() {
    val rig = start()
    rig.desktop.connect(studio)
    rig.emit("auth_required")
    assertTrue(kept.isEmpty())
    rig.desktop.sendCode("1234")
    rig.emit("auth_request", DesktopRig.reply("authOk"))
    assertEquals(studio, rig.desktop.paired.value)
    assertEquals(
        mapOf<String, Any>(
            "name" to "studio", "host" to "192.168.1.20", "port" to 19130, "disconnected" to false),
        kept)
  }

  @Test
  fun afterARestartItConnectsByItselfAndKeepsTrying() {
    paired()
    val rig = start()
    assertEquals(State.Connecting(studio), rig.state)
    rig.advance(Timing.CONNECT_MS)
    assertEquals(State.Lost(studio), rig.state)
    rig.advance(Timing.FIRST_RETRY_MS)
    assertEquals(2, rig.links.size)
  }

  @Test
  fun disconnectHoldsOverARestartUntilThePersonConnects() {
    paired().desktop.disconnect()
    val rig = start()
    assertEquals(State.Disconnected(studio), rig.state)
    assertEquals(studio, rig.desktop.paired.value)
    assertTrue(rig.links.isEmpty())
    rig.desktop.connect(studio)
    assertEquals(State.Connecting(studio), start().state)
  }

  @Test
  fun anotherComputerTakesItsPlaceOnlyWhenItLetsThePhoneIn() {
    val rig = paired()
    val other = Computer("other", "other", 9999)
    rig.desktop.connect(other)
    rig.advance(Timing.CONNECT_MS)
    assertEquals(State.Unreachable(other), rig.state)
    assertEquals(studio, rig.desktop.paired.value)
    rig.desktop.cancel()
    assertEquals(State.Disconnected(studio), rig.state)
    // Given up, not disconnected: the next start connects again.
    assertEquals(State.Connecting(studio), start().state)
    rig.desktop.connect(other)
    rig.emit("auth_granted")
    assertEquals(State.Connecting(other), start().state)
  }

  @Test
  fun onlyTheComputerThatLetThePhoneInIsTriedAgainByItself() {
    val rig = start()
    rig.desktop.connect(studio)
    rig.emit("auth_required")
    rig.close()
    assertEquals(State.Unreachable(studio), rig.state)
    rig.advance(600_000)
    assertEquals(1, rig.links.size)
    val known = paired()
    known.close()
    assertEquals(State.Lost(studio), known.state)
  }

  @Test
  fun anAttemptThatIsGivenUpLeavesTheDisconnectAsItWas() {
    paired().desktop.disconnect()
    val rig = start()
    rig.desktop.connect(studio)
    rig.desktop.cancel()
    assertEquals(State.Disconnected(studio), start().state)
    rig.desktop.connect(studio)
    rig.desktop.connect(Computer("other", "other", 9999))
    assertEquals(State.Disconnected(studio), start().state)
  }

  @Test
  fun resumeAfterAGivenUpAttemptConnectsUnlessThePersonDisconnected() {
    val rig = paired()
    rig.desktop.connect(Computer("other", "other", 9999))
    rig.desktop.cancel()
    rig.desktop.resume()
    assertEquals(State.Connecting(studio), rig.state)
    rig.desktop.disconnect()
    rig.desktop.resume()
    assertEquals(State.Disconnected(studio), rig.state)
  }

  @Test
  fun aCodeThatGetsNoAnswerDoesNotWaitForEver() {
    val rig = start()
    rig.desktop.connect(studio)
    rig.emit("auth_required")
    rig.desktop.sendCode("1234")
    rig.advance(Timing.REPLY_MS)
    assertEquals(State.Unreachable(studio), rig.state)
  }

  @Test
  fun aComputerNotYetThereCanBeLookedForAgain() {
    paired()
    val rig = start()
    rig.advance(Timing.CONNECT_MS)
    rig.desktop.look()
    assertEquals(State.Looking(emptyList()), rig.state)
  }

  @Test
  fun wakingTriesAgainWhatGotNoAnswerAndLooksAgain() {
    val rig = start()
    rig.desktop.connect(studio)
    rig.advance(Timing.CONNECT_MS)
    rig.desktop.wake()
    assertEquals(State.Connecting(studio), rig.state)
    rig.desktop.look()
    rig.stop()
    rig.desktop.wake()
    assertTrue(rig.isLooking)
  }

  @Test
  fun twoComputersOfOneNameAreBothListed() {
    val rig = start()
    rig.desktop.look()
    rig.onFound?.invoke(studio)
    rig.onFound?.invoke(studio.copy(host = "192.168.1.21"))
    assertEquals(2, (rig.state as State.Looking).computers.size)
  }

  @Test
  fun whatCannotBeReadIsAsIfNothingWereKept() {
    val damaged =
        listOf<Map<String, Any>>(
            mapOf("name" to 1, "host" to "a", "port" to 2),
            mapOf("name" to "a", "host" to true, "port" to 2),
            mapOf("name" to "a", "host" to "a", "port" to "2"),
            mapOf("name" to "a", "host" to "a", "port" to 70000),
            mapOf("name" to "a", "host" to "", "port" to 2),
            mapOf("disconnected" to "yes"),
        )
    for (values in damaged) {
      kept.clear()
      kept.putAll(values)
      assertEquals("$values", State.Idle, start().state)
    }
  }
}
