/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui.theme

import androidx.compose.ui.graphics.Color

val Background = Color(0xFF18191A)
val LightBackground = Color(0xFF242526)
val TextColor = Color(0xFFE4E6EB)
val Accent = Color(0xFF2D88FF)

// The design's colours: they mean the same everywhere. Background above is the main ground.
val Ground = Color(0xFF272727)

/** What you touch. */
val Touch = Color(0xFFFFFFFF)

/** A bar runs from low to high frequency. Both draw shapes, never text. */
val LowFrequency = Color(0xFF6178FD)
val HighFrequency = Color(0xFFFF66BF)
val EmphasisDot = Color(0xFFA8BEFF)

/** Outside a clip. */
val SelectedMode = LowFrequency
val Bird = HighFrequency
val LabelOnSelected = Background

/** A limit of this phone. */
val Limit = Color(0xFFFFBE00)
