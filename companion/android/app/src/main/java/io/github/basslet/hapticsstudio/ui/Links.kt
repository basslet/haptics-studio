/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

/** Where the app sends people. Every screen is complete without them. */
object Links {
  const val SOURCE = "https://github.com/basslet/haptics-studio"
  const val DOWNLOAD = "$SOURCE/releases"
  const val REPORT = "$SOURCE/issues/new"
}

/** In the browser. A phone without one offers the address to copy or send. */
fun Context.browse(url: String) = start(Intent(Intent.ACTION_VIEW, url.toUri())) { share(url) }

/** The system's way to send [text] on. */
fun Context.share(text: String) =
    start(
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
            null))

private fun Context.start(intent: Intent, otherwise: () -> Unit = {}) {
  try {
    startActivity(intent)
  } catch (e: ActivityNotFoundException) {
    // Nothing on this phone takes it. Sharing has no other way, and the screen says all it needs to.
    otherwise()
  }
}
