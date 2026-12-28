/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MobileOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.playback.PlayableClip
import io.github.basslet.hapticsstudio.units.Constants
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Ring
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.Hues
import io.github.basslet.hapticsstudio.ui.theme.NoFrequency
import io.github.basslet.hapticsstudio.ui.theme.LessonText

/** One step of a lesson: what is pressed, and one idea in a few lines. */
@Composable
fun LessonScreen(model: PlayModel, route: LearnRoute.Step, back: () -> Unit) {
  val step = route.lesson.steps[route.index]
  val count = route.lesson.steps.size
  val here = stringResource(R.string.step_of, route.index + 1, count)
  val pane = "${stringResource(route.lesson.title)}, $here"
  val pair = step.clips.size > 1
  BoxWithConstraints(Modifier.fillMaxSize().semantics { paneTitle = pane }, Alignment.TopCenter) {
    // What is pressed gives way first; only where the text alone does not fit does it scroll.
    CardGivesWay(
        maxHeight,
        if (pair) 220.dp else 200.dp,
        Modifier.verticalScroll(rememberScrollState()).widthIn(max = 560.dp),
        top = {
          // In line with the card, and as high as the way back of every other screen.
          Box(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 20.dp)) {
            val name = if (route.index == 0) R.string.tab_learn else R.string.back
            BackRow(stringResource(name), here, back)
          }
        },
        card = { StepCard(model, step) },
        text = {
          Column(Modifier.padding(horizontal = 24.dp)) {
            Notes(model, step)
            PageTitle(stringResource(step.title), Modifier.padding(top = 32.dp))
            Paragraph(stringResource(step.text), Modifier.padding(top = 10.dp), style = LessonText)
          }
        },
        button = {
          Box(Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
            val last = route.index == count - 1
            BigButton(stringResource(if (last) R.string.done else R.string.next_word), "next") {
              if (last) model.done()
              else model.push(LearnRoute.Step(route.lesson, route.index + 1))
            }
          }
        })
  }
}

/**
 * A column at least as high as [viewport], whose [card] takes what the others leave, between
 * [smallest] and its largest height, and whose [button] is at the end.
 */
@Composable
private fun CardGivesWay(
    viewport: Dp,
    smallest: Dp,
    modifier: Modifier,
    top: @Composable () -> Unit,
    card: @Composable () -> Unit,
    text: @Composable () -> Unit,
    button: @Composable () -> Unit,
) {
  Layout(listOf(top, card, text, button), modifier.fillMaxWidth()) { (tops, cards, texts, buttons), constraints ->
    val width = constraints.maxWidth
    val free = Constraints(minWidth = width, maxWidth = width)
    val above = tops.single().measure(free)
    val words = texts.single().measure(free)
    val end = buttons.single().measure(free)
    val taken = above.height + words.height + end.height
    val height = (viewport.roundToPx() - taken).coerceIn(smallest.roundToPx(), LARGEST_CARD.roundToPx())
    val middle = cards.single().measure(Constraints.fixed(width, height))
    val all = maxOf(viewport.roundToPx(), taken + height)
    layout(width, all) {
      above.place(0, 0)
      middle.place(0, above.height)
      words.place(0, above.height + height)
      end.place(0, all - end.height)
    }
  }
}

private val LARGEST_CARD = 364.dp
private val PAIR_DIAMETER = 124.dp
private val PAIR_GAP = 20.dp
private val SMALLEST_BARS = 56.dp
private val LARGEST_BARS = 88.dp

@Composable
private fun StepCard(model: PlayModel, step: Lesson.Step) {
  val clips = step.clips.mapNotNull { id -> model.library.find { it.id == id } }
  Box(
      Modifier.fillMaxSize()
          .padding(horizontal = 24.dp)
          .background(Card, RoundedCornerShape(20.dp))
          .padding(8.dp),
      Alignment.Center,
  ) {
    val single = clips.singleOrNull()
    if (single != null) {
      BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        LiveRing(model, Trigger.LESSON, RingStyle.LARGE, Modifier.size(side))
        LessonButton(model, single, side * (170 / 364f), "play")
      }
    } else {
      BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
        // The bars give way to the height, the buttons only to the width.
        val diameter = minOf(PAIR_DIAMETER, maxWidth / clips.size - 4.dp)
        val bars = (maxHeight - diameter - PAIR_GAP).coerceIn(SMALLEST_BARS, LARGEST_BARS)
        Row(Modifier.fillMaxWidth()) {
        for (clip in clips) {
          Column(
              Modifier.weight(1f),
              Arrangement.spacedBy(PAIR_GAP),
              Alignment.CenterHorizontally,
          ) {
            // The margin keeps the bars of neighbours apart.
            LessonBars(model, clip, Modifier.padding(horizontal = 8.dp).widthIn(max = 152.dp).fillMaxWidth().height(bars))
            LessonButton(model, clip, diameter, "play.${clip.id}")
          }
        }
        }
      }
    }
  }
}

@Composable
private fun LessonButton(model: PlayModel, clip: PlayableClip, diameter: Dp, tag: String) {
  PlayButton(
      model, Trigger.LESSON, diameter, tag, clipLine(clip), caption = clip.name, clipId = clip.id)
}

/** What the phone cannot show of a step. */
@Composable
private fun Notes(model: PlayModel, step: Lesson.Step) {
  val apart = Modifier.padding(top = 12.dp)
  if (!model.hasHaptics) {
    // Clips without a sound leave nothing at all.
    val silent = model.library.filter { it.id in step.clips }.all { it.sound == null }
    NoteLine(
        stringResource(if (silent) R.string.no_haptics_silent else R.string.no_haptics_device),
        Icons.Outlined.MobileOff,
        apart,
        limit = true)
  } else if (!model.playsFrequency(step)) {
    step.noFrequency?.let { NoteLine(stringResource(it), Icons.Outlined.GraphicEq, apart, limit = true) }
  }
}

private const val BARS = 16

/** A clip as a row of bars, lit as it plays: longer is stronger, the colour is the frequency. */
@Composable
fun LessonBars(model: PlayModel, clip: PlayableClip, modifier: Modifier = Modifier) {
  // A turn of this ring is the clip, whatever its length.
  val ring = remember(clip) { Ring(clip.shape, Mode.LOOP) }
  val playing = model.lit?.let { it.on == Trigger.LESSON && it.clip.id == clip.id } == true
  var frame by remember { mutableLongStateOf(0L) }
  LaunchedEffect(playing, model.lit) { while (playing) withFrameNanos { frame = it } }
  // The caller gives a fixed height: a canvas with none draws into nothing.
  Canvas(modifier.clearAndSetSemantics {}) {
    // Read while drawing, so that a frame redraws the bars and composes nothing.
    frame.let {}
    val lit =
        if (!playing) null
        else model.elapsed(Trigger.LESSON)?.let { ring.lit(minOf(it, clip.shape.lengthMs - 1L)) }
    val gap = size.width / BARS
    val width = gap * 0.55f
    for (index in 0 until BARS) {
      val at = index * (Constants.barCount - 1) / (BARS - 1)
      val bar = ring.stroke(at, 1)
      val x = gap * (index + 0.5f)
      val base = size.height - width / 2
      if (bar == null) {
        drawLine(NoFrequency, Offset(x, base), Offset(x, base - 1), width * 0.7f, StrokeCap.Round)
        continue
      }
      val colour = Hues[bar.hue]
      drawLine(
          if (lit == null || lit[at]) colour else colour.copy(alpha = 0.28f),
          Offset(x, base),
          Offset(x, base - (size.height - width) * bar.height.toFloat()),
          width,
          StrokeCap.Round)
    }
  }
}
