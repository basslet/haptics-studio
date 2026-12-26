/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)

package io.github.basslet.hapticsstudio.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.WIDE_FROM_DP
import io.github.basslet.hapticsstudio.desktop.Desktop
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter

private const val TAB_TEXT_SCALE = 1.5f

/** The three tabs, and the panel that is open over them. */
@Composable
fun AppShell(model: PlayModel, pairing: Pairing, desktop: Desktop, showStart: () -> Unit) {
  BoxWithConstraints(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
    // An unfolded phone: the clip list stands beside Play.
    val wide = minOf(maxWidth, maxHeight) >= WIDE_FROM_DP.dp
    // The way to a computer covers the tabs.
    if (model.panel == Panel.PAIR) {
      ConnectScreens(pairing.connect, desktop) { model.panel = null }
    } else {
      // Under the connection panel nothing is reached but the panel. The focus group is always
      // there: added above a control that has the focus, it ends the app at the next key.
      val panelFocus = remember { FocusRequester() }
      val covered =
          (if (model.panel == Panel.CONNECT) Modifier.clearAndSetSemantics {} else Modifier)
              .focusProperties {
                enter = {
                  if (model.panel == Panel.CONNECT) panelFocus else FocusRequester.Default
                }
              }
              .focusGroup()
      // The mockups show no tabs on a lesson's steps and on Make your own.
      val overLearn = model.tab == Tab.LEARN && model.learnPath.isNotEmpty()
      Scaffold(covered, bottomBar = { if (!overLearn) Tabs(model) }) { inside ->
        // What the shell has left free of the system's bars, a screen must not leave free again.
        Column(Modifier.padding(inside).consumeWindowInsets(inside).fillMaxSize()) {
          when (model.tab) {
            Tab.PLAY -> PlayScreen(model, wide)
            Tab.LEARN -> LearnScreen(model)
            Tab.SETTINGS -> SettingsScreen(model, desktop, showStart)
          }
        }
      }
      // Counted from when the screen shows, which a slow phone does later than the tap. What the
      // shell shows first follows no tap.
      val shown = remember { booleanArrayOf(false) }
      LaunchedEffect(model.learnPath, model.settingsPath) {
        if (shown[0]) model.arrived()
        shown[0] = true
      }
      if (model.panel == Panel.CONNECT) ConnectionPanel(model, desktop, panelFocus)
      Panels(model)
    }
    // The list is beside Play now.
    LaunchedEffect(wide) { if (wide && model.panel == Panel.CLIPS) model.panel = null }
  }
}

@Composable
private fun Tabs(model: PlayModel) {
  val tabs =
      listOf(
          Triple(Tab.PLAY, R.string.tab_play, Icons.Outlined.PlayCircle),
          Triple(Tab.LEARN, R.string.tab_learn, Icons.AutoMirrored.Outlined.MenuBook),
          Triple(Tab.SETTINGS, R.string.tab_settings, Icons.Outlined.Tune),
      )
  // A tab is a third of the screen wide: past this size "Settings" breaks on a small phone.
  val density = LocalDensity.current
  val capped = Density(density.density, minOf(density.fontScale, TAB_TEXT_SCALE))
  NavigationBar {
    for ((tab, name, icon) in tabs) {
      NavigationBarItem(
          selected = model.tab == tab,
          // Done leaves a lesson and puts the tabs where it was.
          onClick = { model.tap { model.tab = tab } },
          icon = { Icon(icon, null) },
          label = {
            CompositionLocalProvider(LocalDensity provides capped) { Text(stringResource(name)) }
          },
          modifier = Modifier.testTag("tab.${tab.name.lowercase()}"),
          colors =
              NavigationBarItemDefaults.colors(
                  selectedIconColor = Touch,
                  selectedTextColor = Touch,
                  unselectedIconColor = DimText,
                  unselectedTextColor = DimText,
                  indicatorColor = androidx.compose.ui.graphics.Color.Transparent,
              ))
    }
  }
}

/** The system gives a sheet's window the icons of its own light or dark mode. */
@Composable
private fun LightIcons() {
  val view = LocalView.current
  SideEffect {
    val sheet = generateSequence(view.parent) { it.parent }.filterIsInstance<DialogWindowProvider>().firstOrNull()
    val window = sheet?.window ?: return@SideEffect
    WindowCompat.getInsetsController(window, view).apply {
      isAppearanceLightStatusBars = false
      isAppearanceLightNavigationBars = false
    }
  }
}

/** A sheet of the system's: a swipe, a tap beside it and the back gesture close it. */
@Composable
private fun Panels(model: PlayModel) {
  val panel = model.panel?.takeIf { it == Panel.CLIPS || it == Panel.SIMPLER } ?: return
  ModalBottomSheet(
      onDismissRequest = { model.panel = null },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = Card,
      dragHandle = null,
      // At its full height it ends below the status bar.
      modifier = Modifier.statusBarsPadding(),
  ) {
    // A window of its own, which needs to be told again, also that the app is dark in light mode.
    LightIcons()
    val tagged = Modifier.semantics { testTagsAsResourceId = true }
    val close = { model.panel = null }
    when (panel) {
      Panel.CLIPS -> ClipList(model, tagged.fillMaxHeight(0.72f), close)
      Panel.SIMPLER -> SimplerPanel(model, tagged, close)
      // Not sheets from below: the shell shows them.
      Panel.CONNECT,
      Panel.PAIR -> Unit
    }
  }
}
