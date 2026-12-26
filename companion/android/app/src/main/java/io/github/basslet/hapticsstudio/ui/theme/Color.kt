/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui.theme

import androidx.compose.ui.graphics.Color

val Background = Color(0xFF18191A)
val Card = Color(0xFF242526)
val Chip = Color(0xFF2F3031)
val Ground = Color(0xFF272727)
val TextColor = Color(0xFFE4E6EB)
val DimText = Color(0xFFA9ACB2)

/** The paragraphs of a screen of their own. */
val BodyText = Color(0xFFC3C6CC)

/** A button that stands on a card among others of its colour. */
val Raised = Color(0xFF414141)

/** A choice that cannot be made. */
val DisabledText = DimText

/** What you touch. */
val Touch = Color(0xFFFFFFFF)

/** A bar runs from low to high frequency. Both draw shapes, never text. */
val LowFrequency = Color(0xFF6178FD)
val HighFrequency = Color(0xFFFF66BF)
val EmphasisDot = Color(0xFFA8BEFF)

/** The hues of the ring's bars, 0 to 5. */
val Hues =
    listOf(
        LowFrequency,
        Color(0xFF8174F1),
        Color(0xFFA071E4),
        Color(0xFFC06DD8),
        Color(0xFFDF6ACB),
        HighFrequency,
    )

/** A step, a track or an empty bar with no frequency to show. */
val NoFrequency = Color(0xFF5D5D5D)

/** Outside a clip. */
val SelectedMode = LowFrequency
val LabelOnSelected = Background

/** A limit of this phone. */
val Limit = Color(0xFFFFBE00)
