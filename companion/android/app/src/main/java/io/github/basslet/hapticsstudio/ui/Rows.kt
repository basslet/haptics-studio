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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.Chip
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.inter

/** A screen of Learn or Settings: one column that scrolls, also unfolded. */
@Composable
fun ScrollColumn(pane: String, content: @Composable ColumnScope.() -> Unit) {
  Box(Modifier.fillMaxSize().semantics { paneTitle = pane }, Alignment.TopCenter) {
    Column(
        Modifier.verticalScroll(rememberScrollState())
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .padding(16.dp),
        Arrangement.spacedBy(12.dp),
        content = content,
    )
  }
}

/** The way back, with where it leads, and at the other end where this is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackRow(back: String, here: String?, onBack: () -> Unit) {
  FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
    TopButton(back, "back", back = true, action = onBack)
    if (here != null) {
      Text(
          here,
          Modifier.align(Alignment.CenterVertically).padding(horizontal = 8.dp).testTag("here"),
          style = inter(17, FontWeight.SemiBold),
          color = TextColor)
    }
  }
}

/** Rows that belong together, under their heading. */
@Composable
fun RowGroup(title: String, rows: List<@Composable () -> Unit>) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
        title,
        Modifier.padding(horizontal = 16.dp).semantics { heading() },
        style = inter(14, FontWeight.SemiBold),
        color = DimText)
    Rows(rows)
  }
}

@Composable
fun Rows(rows: List<@Composable () -> Unit>) {
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card)) {
    rows.forEachIndexed { index, row ->
      if (index > 0) HorizontalDivider(color = Chip)
      row()
    }
  }
}

/** A row that leads somewhere: a chevron stays in the app, another [icon] leaves it. */
@Composable
fun LinkRow(
    title: String,
    tag: String,
    icon: ImageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
    action: () -> Unit,
) {
  Row(
      Modifier.testTag(tag)
          .fillMaxWidth()
          .clickable(role = Role.Button, onClick = action)
          .heightIn(min = 52.dp)
          .padding(horizontal = 16.dp, vertical = 8.dp),
      Arrangement.spacedBy(12.dp),
      Alignment.CenterVertically,
  ) {
    Text(title, Modifier.weight(1f), style = inter(17), color = TextColor)
    Icon(icon, null, tint = DimText)
  }
}

/** A name and its value, which goes below where the two do not fit side by side. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ValueRow(name: String, value: String) {
  FlowRow(
      Modifier.fillMaxWidth()
          .semantics(mergeDescendants = true) {}
          .heightIn(min = 48.dp)
          .padding(horizontal = 16.dp, vertical = 12.dp),
      Arrangement.SpaceBetween,
  ) {
    Text(name, Modifier.padding(end = 12.dp), style = inter(16), color = TextColor)
    Text(value, style = inter(16), color = DimText)
  }
}
