/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

@file:OptIn(ExperimentalTextApi::class)

package io.github.basslet.hapticsstudio.ui

import android.graphics.Paint
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import io.github.basslet.hapticsstudio.playback.Device
import io.github.basslet.hapticsstudio.ui.theme.inter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FontTest {
  private fun width(weight: FontWeight): Float {
    val family = inter(40, weight).fontFamily as FontListFontFamily
    val font = family.fonts.single() as AndroidFont
    val paint = Paint()
    paint.textSize = 100f
    paint.typeface = font.typefaceLoader.loadBlocking(Device.context, font)
    return paint.measureText("Press the button")
  }

  /** A title was drawn in regular weight when its face was loaded again. */
  @Test
  fun aWeightStaysWhenItsFaceIsLoadedAgain() {
    val bold = width(FontWeight.SemiBold)
    assertEquals(bold, width(FontWeight.SemiBold), 0f)
    assertTrue(bold != width(FontWeight.Normal))
  }
}
