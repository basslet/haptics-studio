/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import io.github.basslet.hapticsstudio.playback.RenderedClip

// The clips of the first screen, of a lesson step and of the test tap: they play through the same
// player and the same rules as Play's, in One-shot and as designed.

/** The demo the first screen plays. */
private const val START_CLIP = "rowing"

/** Clicks from soft to sharp, without a sound. */
const val TEST_TAP = "three_clicks"

/** What the button of [on] plays. */
fun PlayModel.clipOf(on: Trigger): RenderedClip? =
    if (on == Trigger.LESSON) staged.find { it.id == stagedId } else clip

/** What the screen that shows plays; none where Play's clip is on. */
private val PlayModel.stageIds: List<String>
  get() {
    if (isAtStart) return listOf(START_CLIP)
    return when (tab) {
      Tab.PLAY -> emptyList()
      Tab.LEARN ->
          (learnPath.lastOrNull() as? LearnRoute.Step)?.let { it.lesson.steps[it.index].clips }
              ?: emptyList()
      Tab.SETTINGS ->
          if (settingsPath.lastOrNull() == SettingsRoute.Phone) listOf(TEST_TAP) else emptyList()
    }
  }

/**
 * An envelope carries no emphasis, so a clip that has some plays here as its waveform: the steps
 * about emphasis and every other button of these screens play as designed.
 */
private fun RenderedClip.asDesigned() = if (shape.emphasis.isEmpty()) this else copy(envelope = null)

/** Whether what [step], the one that shows, plays is felt with its frequency. */
fun PlayModel.playsFrequency(step: Lesson.Step) =
    // Only a motor that has frequency says which clip it plays with it.
    hasFrequency && (!player.hasFrequency || step.clips.all(player::playsEnvelope))

/** Puts that on, ready ahead of a press. */
internal fun PlayModel.restage() {
  val clips = stageIds.mapNotNull { id -> library.find { it.id == id }?.asDesigned() }
  if (clips == staged) return
  leave()
  staged = clips
  stagedId = clips.firstOrNull()?.id
  ready()
}

/** The button of this clip is about to be pressed: another one stops. */
fun PlayModel.stage(id: String) {
  if (id == stagedId || staged.none { it.id == id }) return
  leave()
  stagedId = id
  ready()
}

/** Another clip on Play stops what Play plays, and leaves a lesson alone. */
internal fun PlayModel.leavePlay() {
  if (staged.isEmpty()) leave()
}

// The second of a double tap would press what stands at that place on the screen that just arrived.

/**
 * Whether the screen that shows takes a tap, counted from when the finger touched: a slow phone
 * works a tap off long after that. A screen reader and a keyboard touch nothing.
 */
val PlayModel.takesTap: Boolean
  get() = arrivedAt?.let { (touchedAt ?: now()) - it >= doubleTapMs } != false

/** Says when the finger that taps touched, for as long as it is down. */
fun Modifier.touchTimes(model: PlayModel) =
    pointerInput(model) {
      awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        model.touchedAt = down.uptimeMillis
        while (awaitPointerEvent(PointerEventPass.Final).changes.any { it.pressed }) Unit
        model.touchedAt = null
      }
    }

/** Another screen of Learn or Settings shows. */
fun PlayModel.arrived() {
  arrivedAt = now()
}

/** A tap, a screen reader's or a keyboard's activation on Learn or Settings. */
fun PlayModel.tap(action: () -> Unit) {
  if (takesTap) action()
}

fun PlayModel.push(route: LearnRoute) = tap {
  learnPath += route
  arrived()
}

fun PlayModel.push(route: SettingsRoute) = tap {
  settingsPath += route
  arrived()
}

/** Done, at the end of a lesson. */
fun PlayModel.done() = tap {
  learnPath = emptyList()
  arrived()
}
