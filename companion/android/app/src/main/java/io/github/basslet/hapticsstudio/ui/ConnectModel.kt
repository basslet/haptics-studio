/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.basslet.hapticsstudio.desktop.AddressError
import io.github.basslet.hapticsstudio.desktop.Computer
import io.github.basslet.hapticsstudio.desktop.ConnectionState
import io.github.basslet.hapticsstudio.desktop.Desktop
import io.github.basslet.hapticsstudio.desktop.Timing

/**
 * Where a person stands on the way to a computer. Which screen that is follows from the page asked
 * for and the state of [Desktop]. To be used on the main thread.
 */
class ConnectModel(private val desktop: Desktop, private val wait: (Int, () -> Unit) -> Unit) {
  sealed interface Step {
    data object Intro : Step

    data object Searching : Step

    data object Nothing : Step

    data object Address : Step

    data object Done : Step

    data class Found(val computers: List<Computer>) : Step

    data class Connecting(val computer: Computer) : Step

    data class Code(val computer: Computer, val wrong: Boolean) : Step

    data class Lost(val computer: Computer) : Step

    data class Refused(val computer: Computer) : Step

    data class Unreachable(val computer: Computer) : Step
  }

  /** What is wrong with the address in the field. */
  sealed interface Problem {
    data class Typed(val error: AddressError) : Problem

    data object Unanswered : Problem
  }

  private enum class Page { INTRO, FIND, ADDRESS }

  private var page by mutableStateOf(Page.INTRO)
  private var error by mutableStateOf<AddressError?>(null)
  private var searchedLong by mutableStateOf(false)
  private var searches = 0
  private var isOpen = false
  private var typed by mutableStateOf("")
  private var digits by mutableStateOf("")

  /** As typed, kept when it is wrong. */
  var address: String
    get() = typed
    set(value) {
      if (value == typed) return
      error = null
      // What got no answer is not tried again while another address is typed.
      if (page == Page.ADDRESS && problem() == Problem.Unanswered) desktop.cancel()
      typed = value
    }

  /** Four digits, also out of a pasted text. */
  var code: String
    get() = digits
    set(value) {
      digits = value.filter { it in '0'..'9' }.take(4)
    }

  fun step(state: ConnectionState = desktop.state.value): Step {
    if (page == Page.INTRO) return Step.Intro
    val atAddress = page == Page.ADDRESS
    return when (state) {
      ConnectionState.Idle,
      is ConnectionState.Disconnected -> if (atAddress) Step.Address else Step.Searching
      is ConnectionState.Looking ->
          when {
            atAddress -> Step.Address
            state.computers.isNotEmpty() -> Step.Found(state.computers)
            searchedLong -> Step.Nothing
            else -> Step.Searching
          }
      is ConnectionState.Connecting -> Step.Connecting(state.computer)
      is ConnectionState.CodeAsked -> Step.Code(state.computer, wrong = false)
      is ConnectionState.CodeWrong -> Step.Code(state.computer, wrong = true)
      is ConnectionState.Connected,
      is ConnectionState.Older -> Step.Done
      // Without clips of it, the computer was not there yet.
      is ConnectionState.Lost ->
          if (desktop.project.project.value != null) Step.Lost(state.computer)
          else if (atAddress) Step.Address else Step.Unreachable(state.computer)
      is ConnectionState.Refused -> Step.Refused(state.computer)
      is ConnectionState.Unreachable ->
          if (atAddress) Step.Address else Step.Unreachable(state.computer)
    }
  }

  fun problem(state: ConnectionState = desktop.state.value): Problem? =
      error?.let(Problem::Typed)
          ?: Problem.Unanswered.takeIf {
            page == Page.ADDRESS &&
                (state is ConnectionState.Unreachable ||
                    state is ConnectionState.Lost && desktop.project.project.value == null)
          }

  /** The person asked for a computer. Only a phone that was never let in is explained to. */
  fun begin() {
    isOpen = true
    code = ""
    error = null
    when (desktop.state.value) {
      is ConnectionState.CodeAsked,
      is ConnectionState.CodeWrong,
      is ConnectionState.Refused -> page = Page.FIND
      else -> if (desktop.paired.value == null) page = Page.INTRO else look()
    }
  }

  /** Past the explanation: from here on the network is touched. */
  fun proceed() = look()

  fun look() {
    page = Page.FIND
    searchedLong = false
    val search = ++searches
    desktop.look()
    wait(Timing.SEARCH_MS) { if (search == searches) searchedLong = true }
  }

  fun connect(to: Computer) {
    code = ""
    desktop.connect(to)
  }

  fun typeAddress() {
    page = Page.ADDRESS
    stopTrying()
  }

  /** Ends the search and the attempt that runs. */
  private fun stopTrying() {
    desktop.stopLooking()
    if (desktop.state.value.isAttempt) desktop.cancel()
  }

  fun connectTyped() {
    code = ""
    error = desktop.connect(address)
  }

  fun submit() {
    if (code.length != 4) return
    desktop.sendCode(code)
    // Ready for the next try.
    code = ""
  }

  /** One step back: to the address if it was typed, else to the computers. */
  fun back() {
    if (page == Page.ADDRESS && desktop.state.value.isAttempt) stopTrying() else look()
  }

  /** The way in was left. A paired computer stays wanted. */
  fun close() {
    isOpen = false
    searches++
    val state = desktop.state.value
    val computer = (state as? ConnectionState.About)?.computer
    if (computer != null && computer == desktop.paired.value) desktop.stopLooking() else stopTrying()
    desktop.resume()
    page = Page.INTRO
  }

  /** The app is no longer seen: looking holds a lock on the Wi-Fi. */
  fun background() {
    searches++
    desktop.stopLooking()
  }

  fun foreground() {
    if (isOpen && page == Page.FIND && desktop.state.value == ConnectionState.Idle) look()
  }

  /** On the way in, not yet or not at all there. */
  private val ConnectionState.isAttempt
    get() =
        when (this) {
          is ConnectionState.Connecting,
          is ConnectionState.CodeAsked,
          is ConnectionState.CodeWrong,
          is ConnectionState.Refused,
          is ConnectionState.Unreachable,
          is ConnectionState.Lost -> true
          ConnectionState.Idle,
          is ConnectionState.Looking,
          is ConnectionState.Connected,
          is ConnectionState.Older,
          is ConnectionState.Disconnected -> false
        }
}
