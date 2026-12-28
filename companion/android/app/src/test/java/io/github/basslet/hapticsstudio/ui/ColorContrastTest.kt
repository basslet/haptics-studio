/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import io.github.basslet.hapticsstudio.ui.theme.Background
import io.github.basslet.hapticsstudio.ui.theme.BodyText
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.Chip
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.DisabledText
import io.github.basslet.hapticsstudio.ui.theme.Ground
import io.github.basslet.hapticsstudio.ui.theme.LabelOnSelected
import io.github.basslet.hapticsstudio.ui.theme.Limit
import io.github.basslet.hapticsstudio.ui.theme.SelectedMode
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.Touch
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Text has at least 4.5:1" of the design. */
class ColorContrastTest {
  private fun contrast(a: Color, b: Color): Float {
    val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
    return (high + 0.05f) / (low + 0.05f)
  }

  private fun assertReadable(text: Color, ground: Color) =
      assertTrue("$text on $ground is ${contrast(text, ground)}:1", contrast(text, ground) >= 4.5f)

  @Test
  fun textIsReadableOnBothGrounds() {
    for (ground in listOf(Background, Ground, Card, Chip)) {
      for (text in listOf(TextColor, BodyText, DimText, Touch, Limit)) assertReadable(text, ground)
    }
  }

  @Test
  fun theLabelsOnWhatIsSelectedAndOnWhatIsTouchedAreReadable() {
    assertReadable(LabelOnSelected, SelectedMode)
    assertReadable(LabelOnSelected, Touch)
  }

  @Test
  fun aChoiceThatCannotBeMadeIsReadableToo() {
    for (ground in listOf(Card, Chip)) assertReadable(DisabledText.compositeOver(ground), ground)
  }
}
