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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.desktop.Desktop
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter

/** Settings, as far as the computer: the rest of the tab is a later part. */
@Composable
fun SettingsScreen(model: PlayModel, desktop: Desktop) {
  val state by desktop.state.collectAsState()
  val paired by desktop.paired.collectAsState()
  val project by desktop.project.project.collectAsState()
  Column(
      Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 24.dp),
      Arrangement.spacedBy(8.dp),
  ) {
    Text(
        stringResource(R.string.tab_settings),
        Modifier.padding(bottom = 12.dp).testTag("title.settings").semantics { heading() },
        style = inter(30, FontWeight.SemiBold),
        color = Touch)
    Text(
        stringResource(R.string.computer),
        Modifier.semantics { heading() },
        style = inter(14, FontWeight.SemiBold),
        color = DimText)
    Row(
        Modifier.testTag("computer")
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button) { model.openConnection() }
            .background(Card)
            .heightIn(min = 56.dp)
            .padding(16.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
      Column(Modifier.weight(1f)) {
        Text(
            paired?.name ?: stringResource(R.string.connect_computer),
            style = inter(17, FontWeight.SemiBold),
            color = TextColor)
        if (paired != null) Text(stringResource(state.words(project != null)), style = inter(15), color = DimText)
      }
      if (!largeText()) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = DimText)
    }
  }
}
