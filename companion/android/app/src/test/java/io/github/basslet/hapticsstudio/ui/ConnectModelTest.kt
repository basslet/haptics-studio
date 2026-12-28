/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.desktop.AddressError
import io.github.basslet.hapticsstudio.desktop.Computer
import io.github.basslet.hapticsstudio.desktop.ConnectionState
import io.github.basslet.hapticsstudio.desktop.DesktopRig
import io.github.basslet.hapticsstudio.desktop.STUDIO
import io.github.basslet.hapticsstudio.desktop.Timing
import io.github.basslet.hapticsstudio.ui.ConnectModel.Problem
import io.github.basslet.hapticsstudio.ui.ConnectModel.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which screen of the way to a computer shows. */
class ConnectModelTest {
  private val kept = mutableMapOf<String, Any>()
  private var rig = DesktopRig(kept = kept)
  private var connect = ConnectModel(rig.desktop) { ms, then -> rig.after(ms, then) }

  private fun restart() {
    rig = DesktopRig(kept = kept)
    connect = ConnectModel(rig.desktop) { ms, then -> rig.after(ms, then) }
  }

  private fun pair() {
    rig.desktop.connect(STUDIO)
    rig.emit("auth_granted")
  }

  private fun open() {
    connect.begin()
    connect.proceed()
  }

  @Test
  fun theNetworkIsTouchedOnlyAfterTheExplanation() {
    connect.begin()
    assertEquals(Step.Intro, connect.step())
    assertFalse(rig.isLooking)
    assertTrue(rig.links.isEmpty())
    connect.proceed()
    assertEquals(Step.Searching, connect.step())
    assertTrue(rig.isLooking)
  }

  @Test
  fun aPairedPhoneIsNotExplainedToAgain() {
    pair()
    rig.desktop.disconnect()
    connect.begin()
    assertEquals(Step.Searching, connect.step())
  }

  @Test
  fun nothingIsFoundAfterAWhileAndAComputerIsListedWheneverItComes() {
    open()
    rig.advance(Timing.SEARCH_MS - 1)
    assertEquals(Step.Searching, connect.step())
    rig.advance(1)
    assertEquals(Step.Nothing, connect.step())
    rig.onFound?.invoke(STUDIO)
    assertEquals(Step.Found(listOf(STUDIO)), connect.step())
    connect.look()
    assertEquals(Step.Searching, connect.step())
  }

  @Test
  fun aWrongAddressKeepsWhatWasTypedAndSaysWhy() {
    open()
    connect.typeAddress()
    assertFalse(rig.isLooking)
    connect.address = "http://studio"
    connect.connectTyped()
    assertEquals(Step.Address, connect.step())
    assertEquals(Problem.Typed(AddressError.FORM), connect.problem())
    assertEquals("http://studio", connect.address)
    connect.address = "studio"
    assertNull(connect.problem())
    connect.connectTyped()
    assertEquals(Step.Connecting(STUDIO), connect.step())
    rig.advance(Timing.CONNECT_MS)
    assertEquals(Step.Address, connect.step())
    assertEquals(Problem.Unanswered, connect.problem())
    assertEquals("studio", connect.address)
  }

  @Test
  fun theCodeFieldTakesAPastedCodeAndAWrongOneIsTypedAgainAtOnce() {
    open()
    connect.connect(STUDIO)
    rig.emit("auth_required")
    connect.code = "12"
    connect.submit()
    assertFalse(rig.link.take().any { it.startsWith("auth_request") })
    connect.code = "Code: 48 27 1"
    assertEquals("4827", connect.code)
    connect.submit()
    assertEquals(listOf("auth_request 4827"), rig.link.take())
    assertEquals("", connect.code)
    rig.emit("auth_request", DesktopRig.reply("authError"))
    assertEquals(Step.Code(STUDIO, wrong = true), connect.step())
    connect.code = "1111"
    connect.submit()
    assertEquals(listOf("auth_request 1111"), rig.link.take())
  }

  @Test
  fun typingAnotherAddressEndsTheTryingOfTheUnansweredOne() {
    open()
    connect.typeAddress()
    connect.address = "studio"
    connect.connectTyped()
    rig.advance(Timing.CONNECT_MS)
    assertEquals(Problem.Unanswered, connect.problem())
    connect.address = "studi"
    assertNull(connect.problem())
    assertTrue(rig.state is ConnectionState.Disconnected)
  }

  @Test
  fun aPairedComputerThatWasNeverThereIsNotCalledLost() {
    pair()
    restart()
    rig.desktop.resume()
    rig.advance(Timing.CONNECT_MS)
    connect.begin()
    assertEquals(Step.Searching, connect.step())
    rig.desktop.connect(STUDIO)
    rig.advance(Timing.CONNECT_MS)
    assertEquals(Step.Unreachable(STUDIO), connect.step())
  }

  @Test
  fun leavingTheWayInGoesBackToThePairedComputer() {
    pair()
    connect.begin()
    connect.connect(Computer("other", "other", 9999))
    connect.close()
    assertEquals(ConnectionState.Connecting(STUDIO), rig.state)
  }

  @Test
  fun backLeavesAnAddressThatGotNoAnswerInOneStep() {
    open()
    connect.typeAddress()
    connect.address = "studio"
    connect.connectTyped()
    rig.advance(Timing.CONNECT_MS)
    assertEquals(Problem.Unanswered, connect.problem())
    connect.back()
    assertEquals(Step.Searching, connect.step())
  }

  @Test
  fun backGoesOneStep() {
    open()
    connect.connect(STUDIO)
    connect.back()
    assertEquals(Step.Searching, connect.step())
    connect.typeAddress()
    connect.address = "studio"
    connect.connectTyped()
    connect.back()
    assertEquals(Step.Address, connect.step())
    assertFalse(rig.link.isOpen)
  }

  @Test
  fun closingGivesUpAnAttemptAndStopsLooking() {
    open()
    connect.close()
    assertFalse(rig.isLooking)
    open()
    connect.connect(STUDIO)
    connect.close()
    assertFalse(rig.link.isOpen)
    // Explained again while never paired.
    connect.begin()
    assertEquals(Step.Intro, connect.step())
  }

  @Test
  fun closingLeavesThePairedComputerWanted() {
    pair()
    restart()
    rig.desktop.resume()
    // The computer has forgotten the phone.
    rig.emit("auth_required")
    connect.begin()
    assertEquals(Step.Code(STUDIO, wrong = false), connect.step())
    connect.close()
    assertTrue(rig.link.isOpen)
    assertTrue(rig.state is ConnectionState.CodeAsked)
  }

  @Test
  fun theBackgroundStopsLookingAndTheForegroundLooksAgain() {
    open()
    connect.background()
    assertFalse(rig.isLooking)
    connect.foreground()
    assertTrue(rig.isLooking)
    connect.typeAddress()
    connect.background()
    connect.foreground()
    assertFalse(rig.isLooking)
    connect.close()
    connect.foreground()
    assertFalse(rig.isLooking)
  }
}
