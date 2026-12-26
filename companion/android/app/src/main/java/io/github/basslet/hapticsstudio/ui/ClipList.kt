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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.desktop.ClipLoading
import io.github.basslet.hapticsstudio.playback.RenderedClip
import io.github.basslet.hapticsstudio.units.Age
import io.github.basslet.hapticsstudio.units.Length
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Ring
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter
import io.github.basslet.hapticsstudio.ui.theme.tabular
import kotlinx.coroutines.delay

/** The clips under their headings: in a panel, or beside Play, where [done] is `null`. */
@Composable
fun ClipList(model: PlayModel, modifier: Modifier = Modifier, done: (() -> Unit)? = null) {
  Column(modifier.testTag("list").padding(12.dp)) {
    val title = model.project ?: stringResource(R.string.demos)
    val computer = model.desk.computer
    val onComputer =
        if (model.project == null || computer == null) null
        else {
          val count = model.clips.size
          stringResource(R.string.clips_on, pluralStringResource(R.plurals.clips, count, count), computer)
        }
    if (done != null) PanelHeader(title, onComputer, done = done)
    else {
      Text(
          title,
          Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp).semantics { heading() },
          style = inter(20, FontWeight.SemiBold),
          color = TextColor)
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      for (section in model.sections) {
        section.title?.let { heading ->
          item {
            Text(
                heading,
                Modifier.padding(start = 16.dp, top = 10.dp).semantics { heading() },
                style = inter(14, FontWeight.SemiBold),
                color = DimText)
          }
        }
        items(section.clips, key = { it.id }) { clip ->
          ClipRow(model, clip, clip.id == model.clip?.id) {
            model.open(clip.id)
            done?.invoke()
          }
        }
      }
      if (model.project != null && model.clips.isNotEmpty()) {
        item {
          Text(
              stringResource(R.string.picking_opens),
              Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
              style = inter(15),
              color = DimText)
        }
      }
    }
  }
}

@Composable
private fun ClipRow(model: PlayModel, clip: RenderedClip, open: Boolean, pick: () -> Unit) {
  val ring = remember(clip) { Ring(clip.shape, Mode.ONESHOT) }
  val words = rememberWords()
  val changed = model.desk.change?.clipId == clip.id
  // Without the age, which changes by itself: a screen reader would never end.
  val state = if (changed) stringResource(R.string.row_changed) else null
  Row(
      Modifier.testTag("row.${clip.id}")
          .semantics { if (state != null) stateDescription = state }
          .fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .selectable(open, onClick = pick)
          .background(if (open) Touch.copy(alpha = 0.1f) else Color.Transparent)
          .heightIn(min = 56.dp)
          .padding(horizontal = 16.dp, vertical = 4.dp),
      Arrangement.spacedBy(12.dp),
      Alignment.CenterVertically,
  ) {
    Canvas(Modifier.size(44.dp).clearAndSetSemantics {}) { ring(ring, null, RingStyle.ROW) }
    // Why there is nothing of it yet, else its length.
    val missing =
        when (model.desk.states[clip.id].takeIf { clip.shape.lengthMs == 0 }) {
          ClipLoading.LOADING -> R.string.length_loading
          ClipLoading.FAILED -> R.string.length_failed
          ClipLoading.LOADED,
          ClipLoading.NO_SOUND,
          null -> null
        }
    val length = missing?.let { stringResource(it) } ?: Length.of(clip.shape.lengthMs, null).listText(words)
    val name: @Composable (Modifier) -> Unit = {
      Column(it) {
        Text(clip.name, style = inter(17, FontWeight.Medium), color = TextColor)
        if (changed) RowAge(model, clip.id)
      }
    }
    val detail: @Composable () -> Unit = {
      Text(length, style = inter(15).tabular, color = DimText)
    }
    // Where the text is large the length goes below the name.
    if (largeText()) {
      Column(Modifier.weight(1f)) {
        name(Modifier)
        detail()
      }
    } else {
      name(Modifier.weight(1f))
      detail()
    }
  }
}

/** It alone redraws as the seconds pass, and a screen reader is not told. */
@Composable
private fun RowAge(model: PlayModel, id: String) {
  var now by remember(model.desk.change) { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(model.desk.change) {
    while (true) {
      delay(1000)
      now = System.currentTimeMillis()
    }
  }
  val words = rememberWords()
  val seconds = model.changeAgeS(id, now) ?: return
  Text(
      stringResource(R.string.row_updated, Age.of(seconds).text(words)),
      Modifier.clearAndSetSemantics {},
      style = inter(14).tabular,
      color = DimText)
}
