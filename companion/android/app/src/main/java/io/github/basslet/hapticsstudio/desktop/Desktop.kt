/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

private fun onMainAfter(ms: Int, then: () -> Unit) {
  // Nothing cancels this; a timer that is out of date is told apart by its number.
  Handler(Looper.getMainLooper()).postDelayed(then, ms.toLong())
}

/**
 * The connection to the desktop, with its project and the project's clips. To be used on the main
 * thread.
 *
 * [isRefused] tells whether the system keeps the app off the local network.
 */
class Desktop(
    private val finder: Finder,
    cache: ClipCache,
    private val makeLink: (Computer) -> Link,
    // shortcut: Android asks no permission for the local network below target API 37.
    private val isRefused: (Computer) -> Boolean = { false },
    private val wait: (ms: Int, then: () -> Unit) -> Unit = ::onMainAfter,
    now: () -> Long = System::currentTimeMillis,
    private val defaultPort: Int = Address.DESKTOP_PORT,
    private val memory: PairedComputer = PairedComputer({ null }) {},
    /** Whether this phone plays envelopes; only then are they asked for. */
    wantsEnvelopes: Boolean = false,
) {
  private val mutableState = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
  val state: StateFlow<ConnectionState> = mutableState.asStateFlow()

  private val mutablePaired = MutableStateFlow(memory.computer)

  /** The computer this phone was last let in by; only another one takes its place. */
  val paired: StateFlow<Computer?> = mutablePaired.asStateFlow()

  private var link: Link? = null
  /**
   * What the person had said about the paired computer before the attempt to reach it that still
   * runs.
   */
  private var wasOff: Boolean? = null
  val project =
      DesktopProject(
          cache, wait, now, { event, fields -> link?.send(event, fields) }, wantsEnvelopes)
  var onTestPattern: (() -> Unit)? = null

  /** Each refusal of a code, also one that leaves the state as it was. */
  var onCodeRefused: (() -> Unit)? = null

  /** Counts the attempts, retries and project requests, so that an old timer does nothing. */
  private var attempts = 0
  private var retries = 0

  private val computer: Computer?
    get() = (mutableState.value as? ConnectionState.About)?.computer

  init {
    finder.onFound = ::found
    if (memory.isOff) paired.value?.let { mutableState.value = ConnectionState.Disconnected(it) }
  }

  /**
   * At the start of the app, and after the way in was left without a choice: a paired phone
   * connects again by itself, unless the person disconnected it.
   */
  fun resume() {
    val now = mutableState.value
    if (now != ConnectionState.Idle && now !is ConnectionState.Disconnected) return
    if (!memory.isOff) paired.value?.let(::connect)
  }

  /** Only while not connected, and with no clips of a lost connection to keep. */
  fun look() {
    val now = mutableState.value
    if (now.isConnected || now is ConnectionState.Lost && project.project.value != null) return
    leave()
    drop()
    mutableState.value = ConnectionState.Looking(emptyList())
    finder.start()
  }

  fun stopLooking() {
    finder.stop()
    if (mutableState.value is ConnectionState.Looking) mutableState.value = ConnectionState.Idle
  }

  fun connect(to: Computer) {
    if (to == paired.value) {
      wasOff = wasOff ?: memory.isOff
      memory.isOff = false
    } else {
      leave()
    }
    finder.stop()
    drop()
    if (computer != to) project.remove()
    mutableState.value = ConnectionState.Connecting(to)
    retries = 0
    open(to)
  }

  /** A typed address; returns why it is not taken. */
  fun connect(address: String): AddressError? =
      when (val typed = Address.parse(address, defaultPort)) {
        is Typed.Taken -> {
          // The paired computer may go by the desktop's name, not by what is typed.
          val at = typed.computer
          connect(paired.value?.takeIf { it.host == at.host && it.port == at.port } ?: at)
          null
        }
        is Typed.Rejected -> typed.reason
      }

  fun sendCode(code: String) {
    val now = mutableState.value
    if (now is ConnectionState.CodeAsked || now is ConnectionState.CodeWrong) {
      // So that a second wrong code is seen.
      mutableState.value = ConnectionState.CodeAsked((now as ConnectionState.About).computer)
      val computer = now.computer
      val attempt = ++attempts
      link?.send("auth_request", JSONObject().put("authCode", code))
      wait(Timing.REPLY_MS) {
        if (attempt == attempts && mutableState.value == ConnectionState.CodeAsked(computer)) {
          failed(computer)
        }
      }
    }
  }

  /** Opens a clip here and on the desktop. */
  fun pick(id: String) = project.pick(id, mutableState.value.isConnected)

  /**
   * By the person: the project's clips go, nothing is tried again, and the app does not connect by
   * itself until the person connects.
   */
  fun disconnect() {
    wasOff = null
    memory.isOff = true
    cancel()
  }

  /** Gives up what is being tried. What the app does at its next start stays as it was. */
  fun cancel() {
    leave()
    finder.stop()
    drop()
    project.remove()
    mutableState.value =
        (paired.value ?: computer)?.let { ConnectionState.Disconnected(it) }
            ?: ConnectionState.Idle
  }

  /** An attempt to reach the paired computer is given up. */
  private fun leave() {
    wasOff?.let { memory.isOff = it }
    wasOff = null
  }

  /** The app came to the front or the network is back. */
  fun wake() {
    when (val now = mutableState.value) {
      is ConnectionState.Lost -> open(now.computer)
      is ConnectionState.Refused -> again(now.computer)
      is ConnectionState.Unreachable -> again(now.computer)
      is ConnectionState.Looking -> finder.start()
      else -> Unit
    }
  }

  private fun again(computer: Computer) {
    mutableState.value = ConnectionState.Connecting(computer)
    retries = 0
    open(computer)
  }

  private fun found(computer: Computer) {
    val looking = mutableState.value as? ConnectionState.Looking ?: return
    val computers = looking.computers.toMutableList()
    val index =
        computers.indexOfFirst { it.name == computer.name && it.host == computer.host }
    if (index >= 0) computers[index] = computer
    else if (computers.size < Limits.COMPUTERS) computers.add(computer)
    mutableState.value = ConnectionState.Looking(computers)
  }

  /** Ends the running connection and every timer about it. */
  private fun drop() {
    attempts++
    link?.onEvent = null
    link?.close()
    link = null
    project.unlink()
  }

  private fun open(computer: Computer) {
    drop()
    val next = makeLink(computer)
    link = next
    // The state's computer, as its name can change while the link is open.
    next.onEvent = { handle(it, this.computer ?: computer) }
    val attempt = attempts
    wait(Timing.CONNECT_MS) { if (attempt == attempts) failed(computer) }
    next.open()
  }

  private fun failed(computer: Computer) {
    drop()
    val isRefusedNow = isRefused(computer)
    // Only a computer that has let the phone in is tried again by itself.
    if (computer == paired.value) {
      wasOff = null
      if (isRefusedNow) {
        mutableState.value = ConnectionState.Refused(computer)
      } else {
        mutableState.value = ConnectionState.Lost(computer)
        retry(computer)
      }
    } else if (mutableState.value is ConnectionState.About) {
      mutableState.value =
          if (isRefusedNow) ConnectionState.Refused(computer)
          else ConnectionState.Unreachable(computer)
    }
  }

  /** With growing pauses. */
  private fun retry(computer: Computer) {
    val pause = minOf(Timing.FIRST_RETRY_MS shl minOf(retries, 16), Timing.LONGEST_RETRY_MS)
    retries++
    val attempt = attempts
    wait(pause) {
      if (attempt == attempts && mutableState.value is ConnectionState.Lost) open(computer)
    }
  }

  private fun handle(event: LinkEvent, computer: Computer) {
    if (event !is LinkEvent.Received) {
      failed(computer)
      return
    }
    when (val message = event.message) {
      // The desktop waits for a person: no timeout from here.
      Message.AuthRequired -> {
        attempts++
        mutableState.value = ConnectionState.CodeAsked(computer)
      }
      Message.AuthGranted -> letIn(computer)
      is Message.AuthResult ->
          if (message.ok) letIn(computer)
          // Only an answer to a code means anything.
          else if (mutableState.value is ConnectionState.CodeAsked) {
            mutableState.value = ConnectionState.CodeWrong(computer)
            onCodeRefused?.invoke()
          }
      // Nothing of a project is taken from a desktop that has not let the phone in.
      else -> if (mutableState.value.isConnected) take(message, computer)
    }
  }

  private fun take(message: Message, sender: Computer) {
    if (message is Message.ProjectArrived) {
      val computer = named(sender, message.computerName)
      // The project is here: stop asking for it, and say whether the desktop is older.
      attempts++
      mutableState.value =
          if (message.isOlder) ConnectionState.Older(computer)
          else ConnectionState.Connected(computer)
    }
    if (message == Message.TestPattern) onTestPattern?.invoke() else project.take(message)
  }

  /** The computer as the desktop calls it; where that is the paired one, so it is kept. */
  private fun named(computer: Computer, name: String?): Computer {
    if (name == null || name == computer.name) return computer
    val known = computer.copy(name = name)
    if (paired.value == computer) {
      mutablePaired.value = known
      memory.computer = known
    }
    return known
  }

  private fun letIn(computer: Computer) {
    attempts++
    retries = 0
    mutablePaired.value = computer
    wasOff = null
    memory.computer = computer
    memory.isOff = false
    mutableState.value = ConnectionState.Connected(computer)
    askProject(Timing.TRIES)
  }

  private fun askProject(tries: Int) {
    attempts++
    link?.send("current_project")
    val attempt = attempts
    wait(Timing.REPLY_MS) { if (attempt == attempts && tries > 1) askProject(tries - 1) }
  }
}
