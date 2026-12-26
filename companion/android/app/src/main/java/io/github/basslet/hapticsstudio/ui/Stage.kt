/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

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

/** Puts that on, ready ahead of a press. */
internal fun PlayModel.restage() {
  val clips = stageIds.mapNotNull { id -> library.find { it.id == id } }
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

/** A second tap while the next screen arrives adds nothing: [on] is the screen that was tapped. */
fun PlayModel.push(route: LearnRoute, on: LearnRoute?) {
  if (learnPath.lastOrNull() == on) learnPath += route
}

fun PlayModel.push(route: SettingsRoute, on: SettingsRoute?) {
  if (settingsPath.lastOrNull() == on) settingsPath += route
}
