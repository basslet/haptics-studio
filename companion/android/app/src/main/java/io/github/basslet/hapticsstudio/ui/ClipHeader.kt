/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.playback.RenderedClip
import io.github.basslet.hapticsstudio.units.Length
import android.animation.ValueAnimator
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.units.Constants
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter
import io.github.basslet.hapticsstudio.ui.theme.tabular
import kotlin.math.abs
import kotlinx.coroutines.delay

/**
 * The clip's name between the arrows, and its length. A swipe on the name changes the clip, a tap
 * opens the list. Where the list stands beside, [wide], the name opens nothing and needs no arrows.
 */
@Composable
fun ClipHeader(model: PlayModel, wide: Boolean) {
  Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    if (!wide) {
      Arrow(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, R.string.previous_clip, "previous") {
        model.step(-1)
      }
    }
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
      Name(model, wide)
      LengthText(model)
    }
    if (!wide) {
      Arrow(Icons.AutoMirrored.Rounded.KeyboardArrowRight, R.string.next_clip, "next") {
        model.step(1)
      }
    }
  }
}

/**
 * The length, and how old the last change is. It alone redraws as the seconds pass, so it is a
 * scope of its own.
 */
@Composable
private fun LengthText(model: PlayModel) {
  val hasSound by model.player.hasSound.collectAsState()
  val volumeZero by model.player.isVolumeZero.collectAsState()
  val leftOut by model.player.leavesEmphasisOut.collectAsState()
  // A test says what the phone takes, as for its frequency.
  val emphasisOut = leftOut && model.hasFrequency
  val id = model.clip?.id
  val ages = model.changeAgeS(id, 0) != null
  var now by remember(model.desk.change) { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(ages, model.desk.change) {
    while (ages) {
      now = System.currentTimeMillis()
      delay(1000)
    }
  }
  var tick by remember { mutableIntStateOf(0) }
  val counts = model.lit?.on == Trigger.PLAY && model.playing == Trigger.PLAY && model.frozenMs == null
  LaunchedEffect(counts) {
    while (counts) {
      delay(100)
      tick++
    }
  }
  // Spoken as it was when the change arrived or the clip was opened: the words a screen reader
  // stands on are read again whenever they change.
  val spokenAtMs = remember(id, model.desk.change) { System.currentTimeMillis() }
  val words = rememberWords()
  val line =
      tick.let {
        model.lengthLine(words, hasSound, volumeZero, ageAtMs = now, withoutEmphasis = emphasisOut)
      }
  val spoken =
      model.lengthLine(
          words,
          hasSound,
          volumeZero,
          counting = false,
          ageAtMs = spokenAtMs,
          spoken = true,
          withoutEmphasis = emphasisOut)
  // As wide as the column: a narrower centred text tells a screen reader its letters off by half
  // of the difference.
  Text(
      line,
      Modifier.fillMaxWidth().testTag("length").semantics { contentDescription = spoken },
      style = inter(15).tabular,
      color = DimText,
      textAlign = TextAlign.Center)
}

/** The app's strings, as the words of lengths and ages take them. */
@Composable
fun rememberWords(): Words {
  val resources = LocalContext.current.resources
  return remember(resources) {
    object : Words {
      override fun string(id: Int, vararg args: Any) = resources.getString(id, *args)

      override fun plural(id: Int, count: Int) = resources.getQuantityString(id, count, count)
    }
  }
}

/** How long a clip of a lesson or of the first screen is. */
@Composable
fun clipLine(clip: RenderedClip): String {
  return Length.of(clip.shape.lengthMs, null).text(rememberWords())
}

/**
 * The length and what is missing, without what changes by itself: the value of a control, which a
 * screen reader speaks on every change.
 */
@Composable
fun lengthLine(model: PlayModel, on: Trigger = Trigger.PLAY): String {
  val hasSound by model.player.hasSound.collectAsState()
  val volumeZero by model.player.isVolumeZero.collectAsState()
  val designed = on == Trigger.DESIGNED
  val player = model.player
  val leftOut by
      (if (designed) player.designedLeavesEmphasisOut else player.leavesEmphasisOut).collectAsState()
  val emphasisOut = leftOut && model.hasFrequency
  return model.lengthLine(
      rememberWords(), hasSound, volumeZero, counting = false, withoutEmphasis = emphasisOut)
}

@Composable
private fun Name(model: PlayModel, wide: Boolean) {
  var drag by remember { mutableFloatStateOf(0f) }
  val step by rememberUpdatedState<(Int) -> Unit> { model.step(it) }
  val choose = stringResource(R.string.choose_clip)
  Row(
      Modifier.testTag("clipName")
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .swipe({ drag = it }) { step(it) }
          .then(
              if (wide) Modifier
              else Modifier.clickable(onClickLabel = choose) { model.panel = Panel.CLIPS })
          .offset { IntOffset(if (ValueAnimator.areAnimatorsEnabled()) drag.toInt() else 0, 0) },
      Arrangement.Center,
      Alignment.CenterVertically,
  ) {
    Text(
        model.clip?.name.orEmpty(),
        Modifier.weight(1f, fill = false),
        style = inter(30, FontWeight.SemiBold, 36.0, -0.4),
        color = Touch,
        textAlign = TextAlign.Center)
    if (!wide) Icon(Icons.Rounded.KeyboardArrowDown, null, tint = DimText)
  }
}

/**
 * A sideways drag: [moved] while it goes, [step] by one clip once it went far enough. A drag that
 * starts upwards or downwards belongs to the page.
 */
private fun Modifier.swipe(moved: (Float) -> Unit, step: (Int) -> Unit) =
    pointerInput(Unit) {
      awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var dragged = false
        var far = 0f
        while (true) {
          val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
          far = change.position.x - down.position.x
          if (!dragged) {
            val up = abs(change.position.y - down.position.y)
            if (up > viewConfiguration.touchSlop && up > abs(far)) break
            dragged = abs(far) > viewConfiguration.touchSlop
          }
          if (!change.pressed) {
            // A consumed release is the system's cancel.
            if (dragged && !change.isConsumed && abs(far) >= Constants.swipeDistance.dp.toPx()) {
              step(if (far < 0) 1 else -1)
            }
            if (dragged) change.consume()
            break
          }
          if (dragged) {
            // Takes the tap away from what is under it.
            change.consume()
            moved(far.coerceIn(-90.dp.toPx(), 90.dp.toPx()))
          }
        }
        moved(0f)
      }
    }

@Composable
private fun Arrow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: Int,
    tag: String,
    on: () -> Unit,
) {
  IconButton(on, Modifier.testTag(tag).size(48.dp, 56.dp)) {
    Icon(icon, stringResource(label), Modifier.size(32.dp), DimText)
  }
}
