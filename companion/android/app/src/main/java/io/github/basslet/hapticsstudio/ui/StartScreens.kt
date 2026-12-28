/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.ui.theme.Background
import io.github.basslet.hapticsstudio.ui.theme.LabelOnSelected
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter

/** The first start: one clip to feel at once, then the computer or the demos. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun StartScreens(model: PlayModel, welcome: Welcome) {
  // Asked for in Settings: back leads there again. At the first start it leaves the app.
  BackHandler(welcome.isAgain) { welcome.done() }
  Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
    if (welcome.screen == Welcome.Screen.FEEL) FeelScreen(model, welcome)
    else ChooseScreen(model, welcome)
  }
}

@Composable
private fun FeelScreen(model: PlayModel, welcome: Welcome) {
  val volumeZero by model.player.isVolumeZero.collectAsState()
  LaunchedEffect(model.playing) { if (model.playing == Trigger.LESSON) welcome.press() }
  BoxWithConstraints(Modifier.fillMaxSize().background(Background).statusBarsPadding()) {
    val height = maxHeight
    val width = maxWidth
    Column(
        // The padding of the bar is inside what scrolls, so the ring runs on behind the bar.
        Modifier.verticalScroll(rememberScrollState())
            .heightIn(min = height)
            .navigationBarsPadding()
            .fillMaxWidth(),
    ) {
      Column(Modifier.padding(horizontal = 24.dp)) {
        Head(welcome)
        Text(
            stringResource(R.string.feel_title),
            Modifier.padding(top = 12.dp).semantics { heading() },
            style = inter(40, FontWeight.SemiBold, 44.0, -0.8),
            color = Touch)
        if (model.forcedVolumeZero ?: volumeZero) {
          NoteLine(
              stringResource(R.string.volume_note),
              Icons.AutoMirrored.Outlined.VolumeOff,
              Modifier.padding(top = 12.dp))
        }
      }
      Spacer(Modifier.weight(1f))
      Feel(model, (width * 0.62f).coerceIn(96.dp, 240.dp))
    }
  }
}

@Composable
private fun Head(welcome: Welcome) {
  Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Image(
        painterResource(R.drawable.bird),
        stringResource(R.string.app_name),
        Modifier.offset(x = (-24).dp).size(118.dp))
    Spacer(Modifier.weight(1f))
    Box(
        Modifier.testTag("welcome.next")
            .clip(RoundedCornerShape(26.dp))
            .clickable(role = Role.Button) { welcome.next() }
            .background(if (welcome.isFelt) Touch else Color.Transparent)
            .sizeIn(minWidth = 64.dp, minHeight = 48.dp)
            .padding(horizontal = 20.dp),
        Alignment.Center,
    ) {
      Text(
          stringResource(if (welcome.isFelt) R.string.next_step else R.string.skip),
          style = inter(16, FontWeight.SemiBold),
          color = if (welcome.isFelt) LabelOnSelected else TextColor)
    }
  }
}

/** The button, inside a ring that reaches past the screen's edges. */
@Composable
private fun Feel(model: PlayModel, diameter: Dp) {
  // Behind the words, which its bars reach up to.
  Box(Modifier.zIndex(-1f).fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
    LiveRing(model, Trigger.LESSON, RingStyle.START, Modifier.size(diameter).requiredSize(diameter * 2.5f))
    model.clipOf(Trigger.LESSON)?.let {
      PlayButton(model, Trigger.LESSON, diameter, "play", clipLine(it), caption = it.name, clipId = it.id)
    }
  }
}

@Composable
private fun ChooseScreen(model: PlayModel, welcome: Welcome) {
  Page(
      buttons = {
        BigButton(stringResource(R.string.connect_computer), "welcome.connect") {
          welcome.done()
          model.openConnection()
        }
        BigButton(stringResource(R.string.try_demos), "welcome.demos", primary = false) { welcome.done() }
      }) {
    Illustration(aboveMiddle)
    PageTitle(stringResource(R.string.choose_title), size = 36, line = 40)
    Paragraph(stringResource(R.string.choose_text))
  }
}
