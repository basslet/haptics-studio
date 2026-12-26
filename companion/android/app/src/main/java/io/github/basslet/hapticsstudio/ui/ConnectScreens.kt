/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.desktop.Computer
import io.github.basslet.hapticsstudio.desktop.Desktop
import io.github.basslet.hapticsstudio.ui.ConnectModel.Step
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter
import io.github.basslet.hapticsstudio.ui.theme.tabular

/** The system's page about this app, where its permissions are. */
fun openAppSettings(context: Context) {
  context.startActivity(
      Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
}

/** The way to a computer: explained, found or typed, and paired with its code. [close] leaves it. */
@Composable
fun ConnectScreens(connect: ConnectModel, desktop: Desktop, close: () -> Unit) {
  val state by desktop.state.collectAsState()
  val step = connect.step(state)
  BackHandler {
    when (step) {
      Step.Address,
      is Step.Code,
      is Step.Connecting -> connect.back()
      else -> close()
    }
  }
  when (step) {
    Step.Intro -> Intro(connect, close)
    // One screen: a computer that appears does not bring it anew.
    Step.Searching,
    is Step.Found -> Find(connect, (step as? Step.Found)?.computers.orEmpty(), close)
    Step.Nothing -> NothingFound(connect, close)
    Step.Address -> AddressScreen(connect, connect.problem(state))
    is Step.Code -> CodeScreen(connect, step.computer, step.wrong)
    is Step.Connecting -> Connecting(connect, step.computer)
    is Step.Refused -> Refused(close)
    is Step.Unreachable -> Unreachable(connect, step.computer, close)
    is Step.Lost -> Lost(connect, step.computer, close)
    // On the way out.
    Step.Done -> Page {}
  }
}

@Composable
private fun Close(close: () -> Unit) = TopButton(stringResource(R.string.close), "close", action = close)

@Composable
private fun TypeInstead(connect: ConnectModel) =
    BigButton(stringResource(R.string.type_instead), "type", primary = false) { connect.typeAddress() }

@Composable
private fun Intro(connect: ConnectModel, close: () -> Unit) {
  Page(
      pane = R.string.intro_title,
      buttons = {
        BigButton(stringResource(R.string.next_step), "continue") { connect.proceed() }
        BigButton(stringResource(R.string.not_now), "notNow", primary = false, action = close)
      }) {
    Illustration(aboveMiddle)
    PageTitle(stringResource(R.string.intro_title))
    StepRow(1, stringResource(R.string.intro_open))
    StepRow(2, stringResource(R.string.intro_wifi))
    Paragraph(stringResource(R.string.intro_ask))
  }
}

@Composable
private fun Find(connect: ConnectModel, computers: List<Computer>, close: () -> Unit) {
  Page(pane = R.string.found_title, buttons = { TypeInstead(connect) }) {
    Close(close)
    PageTitle(stringResource(R.string.found_title))
    if (computers.isNotEmpty()) {
      Column(
          Modifier.clip(RoundedCornerShape(14.dp)).background(Card),
          Arrangement.spacedBy(2.dp),
      ) {
        computers.forEach { Found(it) { connect.connect(it) } }
      }
    }
    Paragraph(
        stringResource(
            if (computers.isEmpty()) R.string.state_looking else R.string.still_looking))
  }
}

@Composable
private fun Found(computer: Computer, pick: () -> Unit) {
  Row(
      Modifier.testTag("computer.${computer.name}")
          .fillMaxWidth()
          .clickable(role = Role.Button, onClick = pick)
          .heightIn(min = 72.dp)
          .padding(horizontal = 16.dp, vertical = 8.dp),
      Arrangement.spacedBy(14.dp),
      Alignment.CenterVertically,
  ) {
    // Where the text is large, the name needs the width.
    if (!largeText()) Icon(Icons.Outlined.Laptop, null, tint = TextColor)
    Column(Modifier.weight(1f)) {
      Text(computer.name, style = inter(17, FontWeight.SemiBold), color = TextColor)
      Text(computer.host, style = inter(15).tabular, color = DimText)
    }
    if (!largeText()) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = DimText)
  }
}

@Composable
private fun NothingFound(connect: ConnectModel, close: () -> Unit) {
  Page(
      pane = R.string.none_title,
      buttons = {
        BigButton(stringResource(R.string.look_again), "lookAgain") { connect.look() }
        TypeInstead(connect)
      }) {
    Close(close)
    PageTitle(stringResource(R.string.none_title))
    StepRow(1, stringResource(R.string.check_open))
    StepRow(2, stringResource(R.string.check_wifi))
    StepRow(3, stringResource(R.string.check_allowed))
    StepRow(4, stringResource(R.string.check_other_phone))
  }
}

@Composable
private fun Refused(close: () -> Unit) {
  val context = LocalContext.current
  Page(
      pane = R.string.refused_title,
      buttons = {
        BigButton(stringResource(R.string.open_settings), "openSettings") { openAppSettings(context) }
        BigButton(stringResource(R.string.back_to_demos), "toDemos", primary = false, action = close)
      }) {
    Close(close)
    PageTitle(stringResource(R.string.refused_title))
    Paragraph(stringResource(R.string.refused_text))
    Paragraph(stringResource(R.string.refused_still))
  }
}

@Composable
private fun Connecting(connect: ConnectModel, computer: Computer) {
  Page(pane = R.string.connecting_title, buttons = { TypeInstead(connect) }) {
    TopButton(stringResource(R.string.back), "back", back = true) { connect.back() }
    PageTitle(stringResource(R.string.connecting_title))
    Paragraph(stringResource(R.string.reaching, computer.name))
    CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally), color = Touch)
  }
}

@Composable
private fun Unreachable(connect: ConnectModel, computer: Computer, close: () -> Unit) {
  Page(
      pane = R.string.no_answer_title,
      buttons = {
        BigButton(stringResource(R.string.try_again), "tryAgain") { connect.connect(computer) }
        TypeInstead(connect)
      }) {
    Close(close)
    PageTitle(stringResource(R.string.no_answer_title))
    Paragraph(stringResource(R.string.did_not_answer, computer.name))
    StepRow(1, stringResource(R.string.check_open))
    StepRow(2, stringResource(R.string.check_wifi))
  }
}

@Composable
private fun Lost(connect: ConnectModel, computer: Computer, close: () -> Unit) {
  Page(
      pane = R.string.lost_title,
      buttons = {
        BigButton(stringResource(R.string.back_to_demos), "toDemos", primary = false, action = close)
        TypeInstead(connect)
      }) {
    Close(close)
    PageTitle(stringResource(R.string.lost_title))
    Paragraph(stringResource(R.string.trying_to_reach, computer.name))
  }
}
