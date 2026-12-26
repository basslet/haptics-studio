/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkColors =
    darkColorScheme(
        primary = Touch,
        onPrimary = LabelOnSelected,
        background = Background,
        onBackground = TextColor,
        surface = Card,
        onSurface = TextColor,
        surfaceVariant = Chip,
        onSurfaceVariant = DimText,
        surfaceContainer = Background,
    )

/** The app is dark, whatever the system's setting. */
@Composable
fun HapticsStudioTheme(content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = DarkColors, typography = Typography, content = content)
}
