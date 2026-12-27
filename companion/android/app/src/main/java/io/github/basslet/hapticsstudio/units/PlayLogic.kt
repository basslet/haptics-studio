/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import kotlin.math.ceil
import kotlin.math.floor

enum class Mode { ONESHOT, HOLD, LOOP, SCROLL }

/** What happens to the play button or the ring. [PlayEvent.Turn.degrees] is clockwise positive. */
sealed interface PlayEvent {
  data class Press(val finger: Int = 1) : PlayEvent

  data class Release(val finger: Int = 1) : PlayEvent

  data class Cancel(val finger: Int = 1) : PlayEvent

  data class Turn(val degrees: Double, val finger: Int = 1) : PlayEvent

  /** A screen reader activates the button. */
  data object Activate : PlayEvent

  data object Leave : PlayEvent

  /** Haptics and sound of the last start are both over. */
  data object Ended : PlayEvent
}

/** A start plays from the beginning and cuts off a play that runs. */
enum class Command { START, STOP }

/** When a clip starts and stops. One instance per clip and mode. */
class PlayLogic(
    val mode: Mode,
    val lengthMs: Int,
    gripDeg: Double = 0.0,
    /** The least time between two hits of Scroll, asked at every turn, because it follows the clip. */
    private val minHitGapMs: () -> Int = { Constants.minHitGapMs },
) {
  private var playing = false

  /** For the start just given: how much of its haptics a waveform plays, `null` for all of it. */
  var hapticsCutMs: Int? = null
    private set

  /** The finger that is down. */
  var finger: Int? = null
    private set

  /** When the finger that is down stopped a long one-shot. */
  private var stoppedAtMs: Long? = null

  /** The grip's position, added up over every turn; 0 is on a step. */
  private var degrees = gripDeg
  private var lastHitMs: Long? = null

  /** Whether [lastHitMs] is a hit of the turn of the finger that is down. */
  private var hitThisTurn = false

  /** A step reached too soon after the last hit. */
  private var due = false

  /** Nothing plays and no finger is down: nothing is lost by starting over. */
  val isIdle: Boolean
    get() = !playing && finger == null

  fun on(event: PlayEvent, atMs: Long): Command? {
    if (lengthMs == 0) return null
    return when (event) {
      is PlayEvent.Press -> press(event.finger, atMs)
      is PlayEvent.Release -> release(event.finger, atMs)
      is PlayEvent.Cancel -> release(event.finger, atMs)
      is PlayEvent.Turn -> turn(event, atMs)
      PlayEvent.Activate -> activate()
      PlayEvent.Leave -> leave()
      PlayEvent.Ended -> {
        playing = false
        null
      }
    }
  }

  private fun press(by: Int, atMs: Long): Command? {
    if (finger != null) return null
    finger = by
    hitThisTurn = false
    return when {
      mode == Mode.SCROLL -> null
      mode == Mode.ONESHOT && playing && lengthMs >= Constants.stoppableLengthMs -> {
        stoppedAtMs = atMs
        stop()
      }
      else -> start()
    }
  }

  private fun release(by: Int, atMs: Long): Command? {
    if (finger != by) return null
    finger = null
    due = false
    if (mode != Mode.ONESHOT) return stop()
    val tapped = stoppedAtMs?.let { atMs - it < Constants.holdToStopMs } == true
    stoppedAtMs = null
    return if (tapped) start() else null
  }

  private fun turn(event: PlayEvent.Turn, atMs: Long): Command? {
    if (mode != Mode.SCROLL || finger != event.finger) return null
    val before = degrees / STEP_DEGREES
    degrees += event.degrees
    val after = degrees / STEP_DEGREES
    // Reaching a step counts in both directions.
    if (floor(after) > floor(before) || ceil(after) < ceil(before)) due = true
    val tooSoon = lastHitMs?.let { atMs - it < minHitGapMs() } == true
    if (!due || tooSoon) return null
    due = false
    val sinceMs = lastHitMs?.takeIf { hitThisTurn }?.let { atMs - it }
    lastHitMs = atMs
    hitThisTurn = true
    return start().also { hapticsCutMs = sinceMs?.let(::cut) }
  }

  /** What is left of a hit [sinceMs] after the last one, while the motor may still be busy. */
  private fun cut(sinceMs: Long): Int? =
      if (sinceMs > Constants.motorRestedAfterMs) null
      else maxOf(Constants.shortestHitMs, sinceMs.toInt() - Constants.motorBusyMs)

  private fun activate(): Command? =
      when {
        mode == Mode.SCROLL || finger != null -> null
        playing -> stop()
        else -> start()
      }

  private fun leave(): Command? {
    finger = null
    stoppedAtMs = null
    due = false
    return stop()
  }

  private fun start(): Command {
    hapticsCutMs = null
    playing = true
    return Command.START
  }

  private fun stop(): Command? {
    if (!playing) return null
    playing = false
    return Command.STOP
  }

  private companion object {
    const val STEP_DEGREES = 360.0 / Constants.scrollStepsPerTurn
  }
}
