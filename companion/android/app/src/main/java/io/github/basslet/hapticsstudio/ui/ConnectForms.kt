/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.desktop.Computer
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter
import io.github.basslet.hapticsstudio.ui.theme.tabular

/** Typing the address: an equal way in. */
@Composable
fun AddressScreen(connect: ConnectModel, problem: ConnectModel.Problem?) {
  Page(pane = R.string.address_title) {
    TopButton(stringResource(R.string.back), "back", back = true) { connect.look() }
    PageTitle(stringResource(R.string.address_title))
    Column {
      Paragraph(stringResource(R.string.address_where))
      Place(R.string.address_mac_name, R.string.address_mac)
      Place(R.string.address_windows_name, R.string.address_windows)
    }
    Field(
        stringResource(R.string.address),
        "address",
        connect.address,
        { connect.address = it },
        inter(24, FontWeight.SemiBold).tabular,
        // A keyboard with the dot and the colon at hand.
        KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Go),
    ) {
      connect.connectTyped()
    }
    if (problem != null) Problem(stringResource(problem.words), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    BigButton(stringResource(R.string.connect), "submit") { connect.connectTyped() }
  }
}

/** Where a computer shows its address, the system it is for in bold. */
@Composable
private fun Place(system: Int, path: Int) {
  val name = stringResource(system)
  val rest = stringResource(path)
  Text(
      buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Touch)) { append(name) }
        append(" $rest")
      },
      style = inter(17),
      color = DimText)
}

@Composable
private fun Problem(text: String, modifier: Modifier = Modifier) {
  NoteLine(text, Icons.Outlined.ErrorOutline, modifier.testTag("problem"), limit = true)
}

/** The four digits the computer shows. */
@Composable
fun CodeScreen(connect: ConnectModel, computer: Computer, wrong: Boolean) {
  Page(pane = R.string.code_title) {
    TopButton(stringResource(R.string.back), "back", back = true) { connect.back() }
    PageTitle(stringResource(R.string.code_title))
    Paragraph(stringResource(R.string.code_shows, computer.name))
    Field(
        stringResource(R.string.code),
        "code",
        connect.code,
        { connect.code = it },
        inter(44, FontWeight.SemiBold).tabular.copy(letterSpacing = 0.4.em, textAlign = TextAlign.Center),
        KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Go),
    ) {
      connect.submit()
    }
    // Announced at each refusal, by [Pairing]: a line that stays is not read again.
    if (wrong) Problem(stringResource(R.string.code_wrong_again))
    BigButton(stringResource(R.string.connect), "submit", enabled = connect.code.length == 4) {
      connect.submit()
    }
  }
}

/** A field under its name, ready for the keys. The whole box takes a finger. */
@Composable
private fun Field(
    label: String,
    tag: String,
    value: String,
    change: (String) -> Unit,
    style: TextStyle,
    keyboard: KeyboardOptions,
    go: () -> Unit,
) {
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  val shape = RoundedCornerShape(14.dp)
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(label, Modifier.clearAndSetSemantics {}, style = inter(15), color = DimText)
    BasicTextField(
        value,
        change,
        Modifier.testTag(tag).focusRequester(focus).fillMaxWidth().semantics { contentDescription = label },
        textStyle = style.copy(color = Touch),
        keyboardOptions = keyboard,
        keyboardActions = KeyboardActions(onGo = { go() }),
        singleLine = true,
        cursorBrush = SolidColor(Touch),
        decorationBox = { input ->
          Box(
              Modifier.fillMaxWidth()
                  .background(Card, shape)
                  .border(1.dp, DimText, shape)
                  .heightIn(min = 64.dp)
                  .padding(horizontal = 20.dp, vertical = 8.dp),
              Alignment.CenterStart,
          ) {
            input()
          }
        })
  }
}
