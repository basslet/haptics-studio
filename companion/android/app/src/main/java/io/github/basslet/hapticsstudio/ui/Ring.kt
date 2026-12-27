/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.units.PlayEvent
import io.github.basslet.hapticsstudio.units.Ring
import io.github.basslet.hapticsstudio.ui.theme.Chip
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.EmphasisDot
import io.github.basslet.hapticsstudio.ui.theme.Hues
import io.github.basslet.hapticsstudio.ui.theme.LabelOnSelected
import io.github.basslet.hapticsstudio.ui.theme.NoFrequency
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * The measures of a ring, as parts of its diameter: where the bars begin, how long the strongest is,
 * from a bar's end to its emphasis dot, the width of a line and the length of the shortest bar.
 * [group] is how many bars one stroke stands for, where the ring is too small for each.
 */
data class RingStyle(
    val inner: Float,
    val bar: Float,
    val gap: Float,
    val line: Float,
    val stub: Float,
    val group: Int = 1,
) {
  companion object {
    val LARGE = RingStyle(106 / 364f, 52 / 364f, 11 / 364f, 4.5f / 364, 3 / 364f)
    /** The ring of the first start, larger than the screen. */
    val START = RingStyle(0.35f, 0.2f, 20 / 600f, 8 / 600f, 5 / 600f)
    val PANEL = RingStyle(46 / 156f, 20 / 156f, 5 / 156f, 2.8f / 156, 3 / 156f)
    val ROW = RingStyle(0.23f, 0.2f, 0.05f, 1.9f / 44, 3 / 44f, group = 2)
  }
}

private const val DARK = 0.28f

/** The bars and dots of a clip. [lit] is `null` while nothing plays; else unlit bars are dimmed. */
fun DrawScope.ring(ring: Ring, lit: List<Boolean>?, style: RingStyle) {
  val side = size.minDimension
  val inner = side * style.inner
  val width = side * style.line
  val stub = side * style.stub
  fun point(bar: Int, radius: Float): Offset {
    val angle = bar.toDouble() / ring.bars.size * 2 * PI - PI / 2
    return center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * radius
  }
  fun line(bar: Int, from: Float, to: Float, colour: Color, stroke: Float) =
      drawLine(colour, point(bar, from), point(bar, to), stroke, StrokeCap.Round)
  fun shade(colour: Color, bar: Int) =
      if (lit == null || lit[bar]) colour else colour.copy(alpha = DARK)
  for (i in ring.bars.indices step style.group) {
    val bar = ring.bars[i]
    if (bar == null) {
      line(i, inner, inner + 1, NoFrequency, width * 0.7f)
    } else {
      val height = ring.bars.drop(i).take(style.group).maxOf { it?.height ?: 0.0 }
      val end = inner + stub + side * style.bar * height.toFloat()
      line(i, inner, end, shade(Hues[bar.hue], i), if (lit?.get(i) == true) width * 1.6f else width)
    }
  }
  for (dot in ring.dots) {
    val height = ring.bars[dot.bar]?.height ?: 0.0
    val colour = shade(EmphasisDot, dot.bar)
    val end = inner + stub + side * style.bar * height.toFloat()
    val top =
        inner + stub + side * style.bar * max(height, dot.strength).toFloat() + side * style.gap
    line(dot.bar, end, top, colour, width * 0.5f)
    line(dot.bar, top, top, colour, width * if (lit?.get(dot.bar) == true) 2.4f else 1.6f)
  }
}

/** The ring of one button. Only its drawing is redone with every frame while its clip plays. */
@Composable
fun LiveRing(model: PlayModel, on: Trigger, style: RingStyle, modifier: Modifier = Modifier) {
  val clip = model.shownClip(on)
  val settings = model.phones.active
  val mode = model.modeOf(on)
  val ring = remember(clip, settings, mode) { model.ring(on) }
  var frame by remember { mutableLongStateOf(0L) }
  val running = model.lit?.on == on && model.frozenMs == null
  LaunchedEffect(running, model.lit) {
    while (running) withFrameNanos { frame = it }
  }
  Canvas(modifier.clearAndSetSemantics {}) {
    model.ringDraws++
    // Read while drawing, so that a frame redraws the ring and composes nothing.
    frame.let { ring(ring, model.elapsed(on)?.let(ring::lit), style) }
  }
}

private fun pressed(model: PlayModel, on: Trigger, touched: Touched) {
  when (touched) {
    is Touched.Down -> model.send(PlayEvent.Press(touched.finger), on)
    is Touched.Move -> Unit
    is Touched.Up -> model.send(PlayEvent.Release(touched.finger), on)
    is Touched.Cancel -> model.send(PlayEvent.Cancel(touched.finger), on)
  }
}

/** The keys that press what has the focus. */
private val PRESS_KEYS = setOf(Key.Enter, Key.NumPadEnter, Key.Spacebar, Key.DirectionCenter)

/** The white button. The press starts on touch down; a system cancel is a release. */
@Composable
fun PlayButton(
    model: PlayModel,
    on: Trigger,
    diameter: Dp,
    tag: String,
    line: String,
    name: String? = null,
    /** A word on the button in place of the triangle. */
    caption: String? = null,
    /** The clip of this button, where the screen has more than one: it is put on before a press. */
    clipId: String? = null,
) {
  // The finger that counts; a second one that lifts changes nothing.
  var down by remember { mutableStateOf<Int?>(null) }
  // The clips of lessons are never empty.
  val empty = clipId == null && (model.clip?.shape?.lengthMs ?: 0) == 0
  val mine = clipId == null || model.stagedId == clipId
  val halted = mine && model.halted == on
  val playing = mine && model.playing == on
  // Reduce Motion, which Android calls "remove animations", drops the press.
  val shrunk = ValueAnimator.areAnimatorsEnabled() && !empty && (down != null || playing)
  val action = stringResource(if (playing) R.string.stop else R.string.play)
  val label = (name ?: caption)?.let { stringResource(R.string.action_of, action, it) } ?: action
  // A lesson and the test tap are screens that have just arrived, too.
  fun takes() = on != Trigger.LESSON || model.takesTap
  val activate = {
    if (takes()) {
      clipId?.let(model::stage)
      model.send(PlayEvent.Activate, on)
    }
  }
  val touched by rememberUpdatedState<(Touched) -> Unit> {
    if (it is Touched.Down && !takes()) return@rememberUpdatedState
    down = down.after(it)
    if (it is Touched.Down) clipId?.let(model::stage)
    // A finger on another button than the one that plays changes nothing by lifting.
    if (clipId == null || model.stagedId == clipId) pressed(model, on, it)
  }
  Box(
      Modifier.size(diameter)
          .testTag(tag)
          .keys {
            val press = it in PRESS_KEYS
            if (press) activate()
            press
          }
          .fingers({ it <= 0.5f }) { touched }
          .spoken(tag, label, line, activate)
          .scale(if (shrunk) 0.96f else 1f)
          .background(if (empty) Chip else Touch, CircleShape),
      contentAlignment = Alignment.Center,
  ) {
    ButtonFace(caption.takeIf { !halted }, halted, empty, diameter)
  }
}

/** The finger that counts after [touched], where this one did. */
private fun Int?.after(touched: Touched): Int? =
    when (touched) {
      is Touched.Down -> this ?: touched.finger
      is Touched.Up -> takeUnless { it == touched.finger }
      is Touched.Cancel -> takeUnless { it == touched.finger }
      is Touched.Move -> this
    }

/** What a screen reader says of a button, and what its tap does. */
private fun Modifier.spoken(tag: String, label: String, line: String, activate: () -> Unit) =
    clearAndSetSemantics {
      testTag = tag
      contentDescription = label
      stateDescription = line
      role = Role.Button
      onClick {
        activate()
        true
      }
    }

/** The triangle or the square on the button, or a word in their place. */
@Composable
private fun ButtonFace(caption: String?, halted: Boolean, empty: Boolean, diameter: Dp) {
  val color = if (empty) DimText else LabelOnSelected
  if (caption != null) {
    Text(
        caption,
        Modifier.padding(horizontal = diameter * CAPTION_PADDING),
        style = captionStyle(caption, diameter),
        color = color,
        textAlign = TextAlign.Center)
  } else {
    Icon(
        if (halted) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
        null,
        Modifier.fillMaxSize(if (halted) 0.4f else 0.52f),
        color)
  }
}

private const val CAPTION_PADDING = 0.1f

/** As large as the person's text is, but never so large that a word breaks: then it shrinks. */
@Composable
private fun captionStyle(caption: String, diameter: Dp): TextStyle {
  val measurer = rememberTextMeasurer()
  val room = with(LocalDensity.current) { (diameter * (1 - 2 * CAPTION_PADDING)).toPx() }
  fun style(size: Int) = inter(size, FontWeight.SemiBold)
  // Large text does not grow in a straight line, so each size is measured.
  val size =
      captionSize(caption, room * 0.95f) { word, size ->
        measurer.measure(word, style(size), softWrap = false).size.width.toFloat()
      }
  return style(size)
}

private const val CAPTION_SIZE = 20
private const val SMALLEST_CAPTION_SIZE = 8

/** The largest size at which every word of [caption] is at most [room] wide. */
fun captionSize(caption: String, room: Float, widthOf: (word: String, size: Int) -> Float): Int {
  val words = caption.split(' ')
  return (CAPTION_SIZE downTo SMALLEST_CAPTION_SIZE).firstOrNull { size ->
    words.all { widthOf(it, size) <= room }
  } ?: SMALLEST_CAPTION_SIZE
}
