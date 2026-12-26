/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.desktop.Address
import io.github.basslet.hapticsstudio.desktop.Change
import io.github.basslet.hapticsstudio.desktop.Computer
import io.github.basslet.hapticsstudio.desktop.ConnectionState
import io.github.basslet.hapticsstudio.desktop.Desktop
import io.github.basslet.hapticsstudio.units.Age
import io.github.basslet.hapticsstudio.units.Constants
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Ring
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.Chip
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.NoFrequency
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter
import io.github.basslet.hapticsstudio.ui.theme.tabular
import kotlinx.coroutines.delay

/**
 * The paired computer: connected or not, the last change, the project, the address and the way out
 * of it. It opens downwards from the top, where the computer's name is.
 */
@Composable
fun ConnectionPanel(model: PlayModel, desktop: Desktop) {
  val close = { model.panel = null }
  BackHandler(onBack = close)
  val shown = remember { MutableTransitionState(!ValueAnimator.areAnimatorsEnabled()) }
  shown.targetState = true
  val name = stringResource(R.string.connect)
  Box(Modifier.fillMaxSize().semantics { paneTitle = name }) {
    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.66f))
            .pointerInput(Unit) { detectTapGestures { close() } })
    AnimatedVisibility(
        shown,
        Modifier.align(Alignment.TopCenter),
        enter = slideInVertically { -it }) {
          Sheet(model, desktop, close)
        }
  }
}

@Composable
private fun Sheet(model: PlayModel, desktop: Desktop, close: () -> Unit) {
  val state by desktop.state.collectAsState()
  val paired by desktop.paired.collectAsState()
  val project by desktop.project.project.collectAsState()
  val change by desktop.project.lastChange.collectAsState()
  val computer = (state as? ConnectionState.About)?.computer ?: paired
  val scroll = rememberScrollState()
  Column(
      Modifier.testTag("panel")
          .widthIn(max = 560.dp)
          .fillMaxWidth()
          .background(Card, RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp))
          // Takes the taps that would close it, and a swipe back up closes it.
          .pointerInput(Unit) { detectTapGestures {} }
          // Only where nothing scrolls: there the swipe would close the panel in its place.
          .swipeUp({ scroll.maxValue == 0 }, close)
          .statusBarsPadding()
          .verticalScroll(scroll)
          .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
      Arrangement.spacedBy(16.dp),
      Alignment.CenterHorizontally,
  ) {
    PanelHeader(computer?.name.orEmpty(), done = close)
    Row(
        Modifier.testTag("status").semantics(mergeDescendants = true) {}.fillMaxWidth(),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
      Dot(state.isConnected)
      Text(stringResource(state.words(project != null)), style = inter(17), color = TextColor)
    }
    change?.let { LastChange(it, desktop) }
    Column(Modifier.fillMaxWidth().background(Chip, RoundedCornerShape(14.dp))) {
      project?.let {
        val clips = pluralStringResource(R.plurals.clips, it.clips.size, it.clips.size)
        InfoRow(stringResource(R.string.project), stringResource(R.string.project_value, it.name, clips))
        HorizontalDivider(color = NoFrequency)
      }
      computer?.let {
        val port = if (it.port == Address.DESKTOP_PORT) "" else ":${it.port}"
        InfoRow(stringResource(R.string.address), it.host + port)
      }
    }
    Actions(model, desktop, state, computer, hasProject = project != null)
    Canvas(Modifier.size(40.dp, 5.dp).clearAndSetSemantics {}) {
      drawRoundRect(NoFrequency, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
    }
  }
}

/**
 * A drag far enough upwards, seen before what is inside takes it; [there] says that there is
 * nothing below to scroll to.
 */
private fun Modifier.swipeUp(there: () -> Boolean, then: () -> Unit) =
    pointerInput(Unit) {
      awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val wasThere = there()
        var change = down
        while (change.pressed) {
          change =
              awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                  ?: return@awaitEachGesture
        }
        if (wasThere && down.position.y - change.position.y > Constants.swipeDistance.dp.toPx()) then()
      }
    }

/** Disconnect is there in every state in which the app would try by itself. */
@Composable
private fun Actions(
    model: PlayModel,
    desktop: Desktop,
    state: ConnectionState,
    computer: Computer?,
    hasProject: Boolean,
) {
  val context = LocalContext.current
  val again = { computer?.let(desktop::connect) ?: Unit }
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    // A value, so that a state added later does not compile without its way on.
    val actions: @Composable () -> Unit =
        when (state) {
          is ConnectionState.Connected,
          is ConnectionState.Older,
          is ConnectionState.Connecting -> {
            {
              Disconnect(desktop)
              NoCodeAgain()
            }
          }
          is ConnectionState.Lost -> {
            {
              Disconnect(desktop)
              if (!hasProject) Another(model)
              NoCodeAgain()
            }
          }
          ConnectionState.Idle,
          is ConnectionState.Looking,
          is ConnectionState.Disconnected -> {
            {
              if (computer != null) BigButton(stringResource(R.string.connect), "again", action = again)
              Another(model)
            }
          }
          is ConnectionState.Unreachable -> {
            {
              BigButton(stringResource(R.string.try_again), "again", action = again)
              Another(model)
              Disconnect(desktop)
            }
          }
          is ConnectionState.CodeAsked,
          is ConnectionState.CodeWrong -> {
            {
              BigButton(stringResource(R.string.enter_code), "enterCode") {
                model.panel = Panel.PAIR
              }
              Disconnect(desktop)
            }
          }
          is ConnectionState.Refused -> {
            {
              BigButton(stringResource(R.string.open_settings), "openSettings") {
                openAppSettings(context)
              }
              Disconnect(desktop)
            }
          }
        }
    actions()
  }
}

@Composable
private fun Disconnect(desktop: Desktop) {
  BigButton(stringResource(R.string.disconnect), "disconnect", primary = false) {
    desktop.disconnect()
  }
}

@Composable
private fun NoCodeAgain() {
  Text(
      stringResource(R.string.no_code_again),
      style = inter(15),
      color = DimText,
      textAlign = TextAlign.Center)
}

@Composable
private fun Another(model: PlayModel) {
  BigButton(stringResource(R.string.connect_other), "other", primary = false) {
    model.panel = Panel.PAIR
  }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun InfoRow(name: String, value: String) {
  FlowRow(
      Modifier.semantics(mergeDescendants = true) {}
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .padding(horizontal = 16.dp, vertical = 12.dp),
      Arrangement.SpaceBetween,
  ) {
    Text(name, Modifier.padding(end = 12.dp), style = inter(16), color = TextColor)
    Text(value, style = inter(16).tabular, color = DimText)
  }
}

@Composable
private fun LastChange(change: Change, desktop: Desktop) {
  val clips by desktop.project.clips.collectAsState()
  Row(
      Modifier.testTag("lastChange")
          .semantics(mergeDescendants = true) {}
          .fillMaxWidth()
          .background(Chip, RoundedCornerShape(16.dp))
          .padding(horizontal = 16.dp, vertical = 18.dp),
      Arrangement.spacedBy(14.dp),
      Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text(stringResource(R.string.last_change), style = inter(15), color = DimText)
      AgeText(change.atMs)
      Text(stringResource(R.string.last_change_in, change.name), style = inter(15), color = DimText)
    }
    val clip = clips[change.clipId]
    if (!largeText() && clip != null) {
      val ring = remember(clip) { Ring(clip.shape, Mode.ONESHOT) }
      Canvas(Modifier.size(68.dp).clearAndSetSemantics {}) { ring(ring, null, RingStyle.ROW) }
    }
  }
}

/** It alone redraws as the seconds pass. */
@Composable
private fun AgeText(atMs: Long) {
  var now by remember(atMs) { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(atMs) {
    while (true) {
      delay(1000)
      now = System.currentTimeMillis()
    }
  }
  val words = rememberWords()
  val age = Age.of(((now - atMs) / 1000).coerceAtLeast(0))
  val spoken = age.spoken(words)
  Text(
      age.text(words),
      Modifier.testTag("age").semantics { contentDescription = spoken },
      style = inter(30, FontWeight.SemiBold).tabular,
      color = Touch)
}
