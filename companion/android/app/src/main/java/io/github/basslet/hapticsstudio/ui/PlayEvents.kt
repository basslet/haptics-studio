/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.units.Command
import io.github.basslet.hapticsstudio.units.Constants
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.PlayEvent
import io.github.basslet.hapticsstudio.units.PlayLogic

// What was touched, and what the player is told to do about it.

/** The finger of a screen reader's turns, which no touch uses. */
private const val READER_FINGER = -1

fun PlayModel.send(event: PlayEvent, on: Trigger = Trigger.PLAY) {
  val clip = clipOf(on) ?: return
  val presses = event is PlayEvent.Press || event == PlayEvent.Activate
  if (event is PlayEvent.Press && event.finger != READER_FINGER) dropReader()
  // One button plays at a time.
  if (presses) for (other in logics.keys.filter { it != on }) send(PlayEvent.Leave, other)
  val mode = modeOf(on)
  val lengthMs = clip.shape.lengthMs
  fun newLogic() = PlayLogic(mode, lengthMs, gripDeg) { player.minHitGapMs }
  var logic = logics[on] ?: newLogic()
  // An edit or another mode counts from the first press that finds the button at rest.
  if (presses && logic.isIdle && (logic.mode != mode || logic.lengthMs != lengthMs)) {
    logic = newLogic()
  }
  logics[on] = logic
  // A finger that decides nothing, a second one, keeps the readout.
  if (event is PlayEvent.Press && logic.finger == null) lastHitAt = null
  val command = logic.on(event, now())
  command?.let { perform(it, on) }
  when {
    event is PlayEvent.Press && command == Command.STOP -> halted = on
    event is PlayEvent.Release || event is PlayEvent.Cancel || event == PlayEvent.Leave ->
        // Only the finger that counts takes the stop symbol with it.
        if (halted == on && logic.finger == null) halted = null
  }
}

private fun PlayModel.perform(command: Command, on: Trigger) {
  lit = null
  if (command == Command.START) {
    starts++
    playing = on
    started = clipOf(on)
  } else {
    playing = null
  }
  // The ring lights once the player says that the start is heard.
  player.perform(
      command,
      modeOf(on) == Mode.LOOP,
      asDesigned = on == Trigger.DESIGNED || on == Trigger.LESSON,
      hapticsCutMs = logics[on]?.hapticsCutMs,
  )
  // Without haptics nothing starts, and no end would come.
  if (command == Command.START && clipOf(on)?.shape?.lengthMs == 0) {
    playing = null
    logics[on]?.on(PlayEvent.Ended, now())
  }
}

/** Haptics and sound are over; the last bars stay lit for their time. */
internal fun PlayModel.ended() {
  val on = playing ?: return
  playing = null
  send(PlayEvent.Ended, on)
  dropReader()
  val number = starts
  val left = litLeftMs()
  if (left <= 0) lit = null else wait(left.toInt()) { if (number == starts) lit = null }
}

/** Every way of leaving Play: another clip, mode or tab, a panel, the background. */
fun PlayModel.leave() {
  for (on in logics.keys.toList()) send(PlayEvent.Leave, on)
  halted = null
  lit = null
}

/** How long ago the ring of this button started, or `null` while it is dark. */
fun PlayModel.elapsed(on: Trigger): Long? {
  val shown = lit?.takeIf { it.on == on } ?: return null
  return frozenMs ?: (now() - shown.startedAt)
}

/** The grip in Scroll moved by [degrees]. */
fun PlayModel.turn(degrees: Double, finger: Int) {
  if (mode != Mode.SCROLL || logics[Trigger.PLAY]?.finger != finger) return
  gripDeg += degrees
  turned = true
  val before = starts
  send(PlayEvent.Turn(degrees, finger))
  if (starts == before) return
  val at = now()
  lastHitAt?.let { gapMs = (at - it).toInt() }
  lastHitAt = at
}

/**
 * A screen reader turns the ring [steps] steps. Its finger stays down, so that the hit is heard to
 * its end.
 */
fun PlayModel.adjust(steps: Int) {
  if (mode != Mode.SCROLL) return
  val previous = lastHitAt
  if (logics[Trigger.PLAY]?.finger != READER_FINGER) {
    send(PlayEvent.Press(READER_FINGER))
    lastHitAt = previous
  }
  turn(steps * 360.0 / Constants.scrollStepsPerTurn, READER_FINGER)
}

private fun PlayModel.dropReader() {
  if (logics[Trigger.PLAY]?.finger == READER_FINGER) send(PlayEvent.Release(READER_FINGER))
}
