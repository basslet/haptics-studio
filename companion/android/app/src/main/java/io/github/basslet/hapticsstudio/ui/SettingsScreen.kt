/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.BuildConfig
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.desktop.Desktop
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Ring
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.inter

/** Settings: this phone, the paired computer, help and what the app is made of. */
@Composable
fun SettingsScreen(model: PlayModel, desktop: Desktop, showStart: () -> Unit) {
  val pop = {
    model.settingsPath = model.settingsPath.dropLast(1)
    model.arrived()
  }
  // The back gesture is no tap, so it never waits.
  BackHandler(model.settingsPath.isNotEmpty() && model.panel == null) { pop() }
  val back = { model.tap(pop) }
  when (val route = model.settingsPath.lastOrNull()) {
    null -> SettingsRows(model, desktop, showStart)
    SettingsRoute.Phone -> ThisPhoneScreen(model, back)
    SettingsRoute.Licences -> LicencesScreen(model, back)
    is SettingsRoute.Text -> LicenceScreen(route.licence, back)
  }
}

@Composable
private fun SettingsRows(model: PlayModel, desktop: Desktop, showStart: () -> Unit) {
  val context = LocalContext.current
  ScrollColumn(stringResource(R.string.tab_settings)) {
    PageTitle(
        stringResource(R.string.tab_settings),
        Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp).testTag("title.settings"))
    ThisPhoneCard(model)
    RowGroup(stringResource(R.string.computer), listOf { ComputerRow(model, desktop) })
    RowGroup(
        stringResource(R.string.help),
        listOf(
            {
              LinkRow(stringResource(R.string.first_screen_again), "again") { model.tap(showStart) }
            },
            {
              LinkRow(stringResource(R.string.report_problem), "report", Icons.Outlined.NorthEast) {
                model.tap { context.browse(Links.REPORT) }
              }
            },
        ))
    RowGroup(
        stringResource(R.string.about),
        listOf(
            {
              LinkRow(stringResource(R.string.licences), "licences") {
                model.push(SettingsRoute.Licences)
              }
            },
            {
              LinkRow(stringResource(R.string.source_code), "source", Icons.Outlined.NorthEast) {
                model.tap { context.browse(Links.SOURCE) }
              }
            },
            // As the build says it.
            { ValueRow(stringResource(R.string.version), BuildConfig.VERSION_NAME) },
        ))
  }
}

@Composable
private fun ThisPhoneCard(model: PlayModel) {
  Row(
      Modifier.testTag("thisPhone")
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .clickable(role = Role.Button) { model.push(SettingsRoute.Phone) }
          .background(Card)
          .heightIn(min = 96.dp)
          .padding(16.dp),
      Arrangement.spacedBy(14.dp),
      Alignment.CenterVertically,
  ) {
    val clip = model.library.find { it.id == "rowing" }
    if (!largeText() && clip != null) {
      val ring = Ring(clip.shape, Mode.ONESHOT)
      Canvas(Modifier.size(68.dp).clearAndSetSemantics {}) { ring(ring, null, RingStyle.PANEL) }
    }
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
      Text(stringResource(R.string.this_phone), style = inter(19, FontWeight.SemiBold), color = TextColor)
      Text(
          stringResource(R.string.this_phone_about, modelNameOfThisPhone),
          style = inter(15),
          color = DimText)
    }
    if (!largeText()) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = DimText)
  }
}

/** The paired computer, or the way to one. */
@Composable
private fun ComputerRow(model: PlayModel, desktop: Desktop) {
  val state by desktop.state.collectAsState()
  val paired by desktop.paired.collectAsState()
  val project by desktop.project.project.collectAsState()
  Row(
      Modifier.testTag("computer")
          .fillMaxWidth()
          .clickable(role = Role.Button) { model.tap(model::openConnection) }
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
      if (paired != null) {
        Text(stringResource(state.words(project != null)), style = inter(15), color = DimText)
      }
    }
    if (!largeText()) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = DimText)
  }
}
