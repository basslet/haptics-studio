/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.units.Dial
import io.github.basslet.hapticsstudio.units.PlayEvent
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.Hues
import io.github.basslet.hapticsstudio.ui.theme.LabelOnSelected
import io.github.basslet.hapticsstudio.ui.theme.NoFrequency
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter
import io.github.basslet.hapticsstudio.ui.theme.tabular
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/**
 * Scroll: white moves out to the grip on the ring, and the middle reads out the time between hits.
 * The grip moves by what the finger moved.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ScrollDial(model: PlayModel, side: Dp, most: Dp) {
  val dial = Dial.from(model.gripDeg, model.turned)
  val clip = model.clip
  val settings = model.phones.active
  val colour = remember(clip, settings) { colourOf(model) }
  val empty = (clip?.shape?.lengthMs ?: 0) == 0
  val gap = model.gapMs
  val value =
      when {
        empty -> stringResource(R.string.length_empty_in_list)
        gap == null -> stringResource(R.string.dial_drag)
        else -> stringResource(R.string.dial_gap, gap)
      }
  val unit =
      stringResource(
          when {
            empty -> R.string.length_empty
            gap == null -> R.string.dial_drag_unit
            else -> R.string.dial_gap_unit
          })
  val ring = stringResource(R.string.ring)
  // Where each finger was last.
  val angles = remember { mutableMapOf<Int, Double>() }
  val touched by rememberUpdatedState<(Touched) -> Unit> { touched(model, angles, it) }
  Readout(side, most, value, unit) { size ->
    Canvas(
        Modifier.size(size)
            .keys {
              val steps = if (it == Key.DirectionLeft) -1 else if (it == Key.DirectionRight) 1 else 0
              if (steps != 0) model.adjust(steps)
              steps != 0
            }
            .fingers({ it in 0.3f..0.5f }) { touched }
            .clearAndSetSemantics {
              testTag = "dial"
              contentDescription = ring
              stateDescription = "$value $unit"
              // Always in the middle, so that a screen reader can turn either way without end.
              progressBarRangeInfo = ProgressBarRangeInfo(0f, -1f..1f, 1)
              setProgress {
                model.adjust(it.sign.toInt())
                it != 0f
              }
            }) {
          dial(dial, colour)
        }
  }
}

/**
 * The dial with its two lines, in the middle of the ring. Where they do not fit there the ring grows,
 * to [most] at the widest; where that is not enough they go below it.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Readout(
    side: Dp,
    most: Dp,
    value: String,
    unit: String,
    ring: @Composable (Dp) -> Unit,
) {
  SubcomposeLayout {
    val words =
        subcompose("words") {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // The dial says both.
                fun line(tag: String) =
                    Modifier.fillMaxWidth().testTag(tag).semantics { invisibleToUser() }
                Text(value, line("dial.value"), Touch, style = inter(34, FontWeight.SemiBold).tabular, textAlign = TextAlign.Center)
                Text(unit, line("dial.unit"), DimText, style = inter(15), textAlign = TextAlign.Center)
              }
            }
            .single()
    fun fits(ringPx: Int) =
        words.minIntrinsicWidth(Constraints.Infinity) <= ringPx / 2 &&
            words.minIntrinsicHeight(ringPx / 2) <= ringPx * 2 / 5
    val widest = most.roundToPx()
    val inside =
        generateSequence(side) { it + 8.dp }.map { it.roundToPx() }.takeWhile { it <= widest }.firstOrNull(::fits)
    val below = if (inside != null) null else words.measure(Constraints.fixedWidth(widest))
    val dial =
        inside
            ?: minOf(widest, maxOf(SMALLEST_RING.roundToPx(), side.roundToPx() - below!!.height))
    val drawn = subcompose("ring") { ring(dial.toDp()) }.single().measure(Constraints.fixed(dial, dial))
    val middle = below ?: words.measure(Constraints.fixedWidth(dial / 2))
    val width = if (below == null) dial else widest
    layout(width, if (below == null) dial else dial + below.height) {
      drawn.place((width - dial) / 2, 0)
      middle.place((width - middle.width) / 2, if (below == null) (dial - middle.height) / 2 else dial)
    }
  }
}

private fun touched(model: PlayModel, angles: MutableMap<Int, Double>, touched: Touched) {
  when (touched) {
    is Touched.Down -> {
      angles[touched.finger] = touched.angle
      model.send(PlayEvent.Press(touched.finger))
    }
    is Touched.Move -> {
      val last = angles[touched.finger] ?: return
      angles[touched.finger] = touched.angle
      // The short way round.
      model.turn((touched.angle - last).mod(360.0).let { if (it > 180) it - 360 else it }, touched.finger)
    }
    is Touched.Up -> {
      angles.remove(touched.finger)
      model.send(PlayEvent.Release(touched.finger))
    }
    is Touched.Cancel -> {
      angles.remove(touched.finger)
      model.send(PlayEvent.Cancel(touched.finger))
    }
  }
}

/** The colour of the open clip's middle frequency, as it plays. */
internal fun colourOf(model: PlayModel): Color {
  val bars = model.ring(Trigger.PLAY, model.clip).bars.filterNotNull()
  val hues = bars.filter { it.height > 0.05 }.map { it.hue }
  return if (hues.isEmpty()) NoFrequency else Hues[hues.average().roundToInt()]
}

private fun DrawScope.dial(dial: Dial, colour: Color) {
  val unit = size.minDimension / 364
  val radius = 146 * unit
  fun point(degrees: Double, at: Float) =
      center +
          Offset(cos(Math.toRadians(degrees)).toFloat(), sin(Math.toRadians(degrees)).toFloat()) * at
  fun line(from: Offset, to: Offset, shade: Color, width: Float) =
      drawLine(shade, from, to, width, StrokeCap.Round)
  drawCircle(Card, radius, style = Stroke(64 * unit))
  dial.steps.forEachIndexed { i, step ->
    if (step == 0) return@forEachIndexed
    val degrees = 360.0 / dial.steps.size * i
    line(
        point(degrees, radius - 10 * unit),
        point(degrees, radius + 10 * unit),
        colour.copy(alpha = if (step == 2) 1f else 0.65f),
        (if (step == 2) 9 else 6) * unit)
  }
  if (dial.arrows) arrows(dial.grip, radius, unit, ::point)
  val grip = point(dial.grip, radius)
  drawCircle(Touch, 29 * unit, grip)
  // Three lines along the way it moves.
  val angle = Math.toRadians(dial.grip)
  val along = Offset(cos(angle).toFloat(), sin(angle).toFloat())
  val across = Offset(-along.y, along.x)
  for (offset in listOf(-7, 0, 7)) {
    val middle = grip + across * (offset * unit)
    line(middle - along * (9 * unit), middle + along * (9 * unit), LabelOnSelected, 2.5f * unit)
  }
}

/** Before the first turn: two arrows on each side of the grip. */
private fun DrawScope.arrows(
    grip: Double,
    radius: Float,
    unit: Float,
    point: (Double, Float) -> Offset,
) {
  for (direction in listOf(-1, 1)) {
    for ((tail, tip) in listOf(21.2 to 25.8, 28.6 to 33.2)) {
      val from = grip + direction * tail
      val path =
          Path().apply {
            val start = point(from, radius - 9 * unit)
            val end = point(from, radius + 9 * unit)
            val middle = point(grip + direction * tip, radius)
            moveTo(start.x, start.y)
            lineTo(middle.x, middle.y)
            lineTo(end.x, end.y)
          }
      drawPath(
          path,
          Touch.copy(alpha = 0.75f),
          style = Stroke(4 * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
  }
}
