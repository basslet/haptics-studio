/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.MobileOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.units.Constants
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.Chip
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter

/**
 * Play: the clip's name, its ring, the modes and the way to the simpler phone. On an unfolded phone
 * the clip list stands beside it.
 */
@Composable
fun PlayScreen(model: PlayModel, wide: Boolean) {
  Row(Modifier.fillMaxSize()) {
    if (wide) ClipList(model, Modifier.weight(1f).fillMaxSize().background(Card))
    PlayColumn(model, wide, Modifier.weight(1f))
  }
}

@Composable
private fun PlayColumn(model: PlayModel, wide: Boolean, modifier: Modifier) {
  // Without the running time: a screen reader speaks every change of the button's state.
  val line = lengthLine(model)
  SideEffect { model.playCompositions++ }
  BoxWithConstraints(modifier.fillMaxSize()) {
    // The ring gives way first; only where the text alone does not fit does Play scroll.
    RingGivesWay(
        maxHeight,
        Modifier.verticalScroll(rememberScrollState()),
        above = {
          TopBar(model, wide)
          if (!model.hasHaptics) {
            NoteLine(
                stringResource(R.string.no_haptics_device), Icons.Outlined.MobileOff, NOTE, limit = true)
          }
          model.desk.note?.let {
            NoteLine(stringResource(it.words), Icons.Outlined.Laptop, NOTE.testTag("note"))
          }
          if (!model.desk.isEmptyProject) {
            Spacer(Modifier.heightIn(min = 8.dp))
            ClipHeader(model, wide)
          }
        },
        ring = { if (model.desk.isEmptyProject) NoClips() else RingArea(model, line) },
        below = {
          if (model.desk.isEmptyProject) return@RingGivesWay
          val long = (model.clip?.shape?.lengthMs ?: 0) >= Constants.stoppableLengthMs
          // Its room is held in every mode, so that the play button stays in place.
          if (long) StopHint(model)
          Column(Modifier.padding(horizontal = 20.dp)) { ModePicker(model) }
          Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { SimplerButton(model) }
        })
  }
}

private val NOTE = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp)

/** A column of the height [viewport] whose [ring] takes what the others leave. */
@Composable
private fun RingGivesWay(
    viewport: Dp,
    modifier: Modifier,
    above: @Composable () -> Unit,
    ring: @Composable () -> Unit,
    below: @Composable () -> Unit,
) {
  Layout(listOf(above, ring, below), modifier.fillMaxWidth()) { (top, middle, bottom), constraints ->
    val width = constraints.maxWidth
    val free = Constraints(maxWidth = width)
    val tops = top.map { it.measure(free) }
    val bottoms = bottom.map { it.measure(free) }
    val taken = tops.sumOf { it.height } + bottoms.sumOf { it.height }
    val left = maxOf(SMALLEST_RING.roundToPx(), viewport.roundToPx() - taken)
    // At least what is left; a ring with words below it takes more.
    val rings = middle.map { it.measure(Constraints(width, width, left)) }
    val height = taken + rings.sumOf { it.height }
    layout(width, height) {
      var y = 0
      for (part in tops + rings + bottoms) {
        part.place((width - part.width) / 2, y)
        y += part.height
      }
    }
  }
}

/** Below this the ring cannot be dragged: its band would be narrower than a finger. */
internal val SMALLEST_RING = 160.dp

/** The ring and, in its middle, what is pressed. */
@Composable
private fun RingArea(model: PlayModel, line: String) {
  BoxWithConstraints(Modifier.fillMaxWidth(), Alignment.Center) {
    val most = maxWidth - 26.dp
    val side = minOf(most, minHeight)
    if (model.mode == Mode.SCROLL) ScrollDial(model, side, most)
    else {
      LiveRing(model, Trigger.PLAY, RingStyle.LARGE, Modifier.size(side))
      PlayButton(model, Trigger.PLAY, side * (170 / 364f), "play", line)
    }
  }
}

/** A project without clips. */
@Composable
private fun NoClips() {
  Column(
      Modifier.fillMaxWidth().padding(24.dp),
      Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
      Alignment.CenterHorizontally,
  ) {
    Text(
        stringResource(R.string.no_clips_title),
        Modifier.fillMaxWidth().semantics { heading() },
        style = inter(30, FontWeight.SemiBold),
        color = Touch,
        textAlign = TextAlign.Center)
    Text(
        stringResource(R.string.no_clips_text),
        Modifier.fillMaxWidth(),
        style = inter(17),
        color = DimText,
        textAlign = TextAlign.Center)
  }
}

/** The source and the way to a computer, in two rows where one is too narrow. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopBar(model: PlayModel, wide: Boolean) {
  FlowRow(
      Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp),
      Arrangement.SpaceBetween,
      Arrangement.spacedBy(4.dp),
  ) {
    if (!wide) {
      Text(
          model.project ?: stringResource(R.string.demos),
          Modifier.align(Alignment.CenterVertically).padding(end = 8.dp).semantics { heading() },
          style = inter(17, FontWeight.SemiBold),
          color = TextColor)
    } else {
      Spacer(Modifier)
    }
    ConnectButton(model)
  }
}

/** The computer's name once there is one. */
@Composable
private fun ConnectButton(model: PlayModel) {
  val computer = model.desk.computer
  val state =
      computer?.let {
        stringResource(if (model.desk.isLive) R.string.state_connected else R.string.state_not_connected)
      }
  Row(
      Modifier.testTag("connect")
          .clip(RoundedCornerShape(24.dp))
          .clickable(role = Role.Button) { model.openConnection() }
          .background(Chip)
          .heightIn(min = 48.dp)
          .padding(horizontal = 16.dp, vertical = 4.dp)
          .semantics { if (state != null) stateDescription = state },
      Arrangement.spacedBy(8.dp),
      Alignment.CenterVertically,
  ) {
    if (!largeText()) Icon(Icons.Outlined.Laptop, null, Modifier.size(20.dp), TextColor)
    Text(
        computer ?: stringResource(R.string.connect),
        Modifier.weight(1f, fill = false),
        style = inter(14, FontWeight.SemiBold),
        color = TextColor)
    if (computer != null) Dot(model.desk.isLive)
  }
}

/** There while a long one-shot plays. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun StopHint(model: PlayModel) {
  val shown =
      model.mode == Mode.ONESHOT &&
          (model.playing == Trigger.PLAY || model.halted == Trigger.PLAY)
  Text(
      stringResource(R.string.stop_hint),
      Modifier.fillMaxWidth()
          .padding(start = 20.dp, end = 20.dp, bottom = 8.dp)
          .drawWithContent { if (shown) drawContent() }
          .semantics { if (!shown) invisibleToUser() },
      style = inter(15),
      color = DimText,
      textAlign = TextAlign.Center)
}
