/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.inter

/** The licences of what the app carries. */
@Composable
fun LicencesScreen(model: PlayModel, back: () -> Unit) {
  val title = stringResource(R.string.licences)
  ScrollColumn(title) {
    BackRow(stringResource(R.string.tab_settings), title, back)
    Rows(
        Licence.all.map { licence ->
          {
            LinkRow(licence.name, "licence.${licence.file}") {
              model.push(SettingsRoute.Text(licence))
            }
          }
        })
  }
}

/** One licence text: the words of its file, with each paragraph on one line. */
@Composable
fun LicenceScreen(licence: Licence, back: () -> Unit) {
  val assets = LocalContext.current.assets
  // The test of the licences reads every file.
  val text = remember(licence) {
    unwrapped(assets.open(licence.file).bufferedReader().use { it.readText() })
  }
  ScrollColumn(licence.name) {
    BackRow(stringResource(R.string.licences), licence.name, back)
    Text(text, Modifier.testTag("licence.text"), style = inter(14), color = DimText)
  }
}
