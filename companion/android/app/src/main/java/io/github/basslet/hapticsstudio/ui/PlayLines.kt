/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.desktop.ClipLoading
import io.github.basslet.hapticsstudio.units.Age
import io.github.basslet.hapticsstudio.units.Length
import io.github.basslet.hapticsstudio.units.Mode

// The line below the clip's name, and what it takes from the desktop.

/** Why there is nothing of the open clip to play yet, or `null`. */
val PlayModel.missing: Int?
  get() {
    val clip = clip?.takeIf { it.shape.lengthMs == 0 } ?: return null
    return when (desk.states[clip.id]) {
      ClipLoading.LOADING -> R.string.length_loading
      ClipLoading.FAILED -> R.string.length_failed
      ClipLoading.LOADED,
      ClipLoading.NO_SOUND,
      null -> null
    }
  }

/**
 * Seconds since the clip [id] was last changed on the computer, while that says something: a lost
 * connection brings no changes.
 */
fun PlayModel.changeAgeS(id: String?, nowMs: Long): Long? {
  val change = desk.change?.takeIf { it.clipId == id && desk.note != Desk.Note.LOST } ?: return null
  return ((nowMs - change.atMs) / 1000).coerceAtLeast(0)
}

/**
 * The length of the open clip and what is missing of it; while it plays, the time within it, if the
 * line is [counting]. With the time [ageAtMs] it also says how old the last change is, in the words
 * of a screen reader if [spoken]; without it the line is what a control may carry, as nothing in it
 * changes by itself.
 */
fun PlayModel.lengthLine(
    words: Words,
    hasSound: Boolean,
    volumeZero: Boolean,
    counting: Boolean = true,
    ageAtMs: Long? = null,
    spoken: Boolean = false,
    withoutEmphasis: Boolean = false,
): String {
  val lengthMs = shownClip(Trigger.PLAY)?.shape?.lengthMs ?: 0
  val counts = counting && mode != Mode.SCROLL && playing == Trigger.PLAY
  var elapsed = if (counts) elapsed(Trigger.PLAY) else null
  // A loop counts each turn anew.
  if (mode == Mode.LOOP && lengthMs > 0) elapsed = elapsed?.rem(lengthMs)
  val why = missing
  var line = why?.let(words::string) ?: Length.of(lengthMs, elapsed).text(words)
  val isPlayable = why == null && lengthMs > 0
  if (isPlayable) {
    if (withoutEmphasis) line = words.string(R.string.length_without_emphasis, line)
    if (!hasSound) line = words.string(R.string.length_no_sound, line)
    else if (forcedVolumeZero ?: volumeZero) line = words.string(R.string.length_volume_off, line)
    if (desk.states[clip?.id] == ClipLoading.FAILED) {
      line = words.string(R.string.length_change_failed, line)
    }
  }
  if (ageAtMs == null) return line
  if (desk.isRetrying) return words.string(R.string.length_retrying, line)
  val age = Age.of(changeAgeS(clip?.id, ageAtMs).takeIf { isPlayable } ?: return line)
  return words.string(
      R.string.length_updated, line, if (spoken) age.spoken(words) else age.text(words))
}
