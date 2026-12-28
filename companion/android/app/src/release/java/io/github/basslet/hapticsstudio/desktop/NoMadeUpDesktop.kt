// SPDX-License-Identifier: MIT

package io.github.basslet.hapticsstudio.desktop

import android.content.res.AssetManager

/** A release build makes up no desktop. */
@Suppress("UNUSED_PARAMETER")
internal fun madeUpDesktop(
    state: String,
    assets: AssetManager,
    post: (ms: Int, () -> Unit) -> Unit,
): MadeUpDesktop? = null
