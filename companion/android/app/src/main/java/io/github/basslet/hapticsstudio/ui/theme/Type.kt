/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

@file:OptIn(ExperimentalTextApi::class)

package io.github.basslet.hapticsstudio.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import io.github.basslet.hapticsstudio.R

/** Inter draws large text tighter; a browser picks that by itself, and here it is said. */
private fun family(size: Int, weight: FontWeight) =
    FontFamily(
        Font(
            R.font.inter,
            weight,
            variationSettings =
                FontVariation.Settings(
                    FontVariation.weight(weight.weight), FontVariation.opticalSizing(size.sp)),
        ))

/** Inter at a size that follows the system's text size. */
fun inter(
    size: Int,
    weight: FontWeight = FontWeight.Normal,
    line: Double = size * 1.3,
    spacing: Double = 0.0,
) =
    TextStyle(
        fontFamily = family(size, weight),
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = spacing.sp,
    )

/** The paragraphs of a screen of their own, and the looser text of a lesson. */
val ParagraphText = inter(17, line = 25.0).open()
val LessonText = inter(18, line = 27.0).open()

/** As the mockups space lines: the first and the last are as high as the others. */
private fun TextStyle.open() =
    copy(
        lineHeightStyle =
            LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))

/** For values: tabular figures, so that a number that counts does not jump. */
val TextStyle.tabular
  get() = copy(fontFeatureSettings = "tnum")

/** For what the system's own controls write; nothing is smaller than 14. */
val Typography =
    Typography(
        bodyLarge = inter(16),
        bodyMedium = inter(15),
        bodySmall = inter(14),
        labelLarge = inter(14, FontWeight.SemiBold),
        labelMedium = inter(14, FontWeight.SemiBold),
        labelSmall = inter(14),
    )
