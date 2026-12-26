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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.playback.RenderedClip
import io.github.basslet.hapticsstudio.units.Length
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Ring
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter
import io.github.basslet.hapticsstudio.ui.theme.tabular

/** The clips under their headings: in a panel, or beside Play, where [done] is `null`. */
@Composable
fun ClipList(model: PlayModel, modifier: Modifier = Modifier, done: (() -> Unit)? = null) {
  Column(modifier.testTag("list").padding(12.dp)) {
    val title = stringResource(R.string.demos)
    if (done != null) PanelHeader(title, done)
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
          ClipRow(clip, clip.id == model.clip?.id) {
            model.open(clip.id)
            done?.invoke()
          }
        }
      }
    }
  }
}

@Composable
private fun ClipRow(clip: RenderedClip, open: Boolean, pick: () -> Unit) {
  val ring = remember(clip) { Ring(clip.shape, Mode.ONESHOT) }
  val resources = androidx.compose.ui.platform.LocalContext.current.resources
  val words =
      object : Words {
        override fun string(id: Int, vararg args: Any) = resources.getString(id, *args)

        override fun plural(id: Int, count: Int) = resources.getQuantityString(id, count, count)
      }
  Row(
      Modifier.testTag("row.${clip.id}")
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
    val length = Length.of(clip.shape.lengthMs, null).listText(words)
    val name: @Composable (Modifier) -> Unit = {
      Text(clip.name, it, style = inter(17, FontWeight.Medium), color = TextColor)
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
