/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import io.github.basslet.hapticsstudio.playback.Device
import org.junit.Assert.assertEquals
import org.junit.Test

class LinksTest {
  @Test
  fun aPhoneWithoutABrowserIsOfferedTheAddressToSendOn() {
    val started = mutableListOf<Intent>()
    val phone =
        object : ContextWrapper(Device.context) {
          override fun startActivity(intent: Intent) {
            if (intent.action == Intent.ACTION_VIEW) throw ActivityNotFoundException()
            started.add(intent)
          }
        }
    phone.browse(Links.REPORT)
    @Suppress("DEPRECATION")
    val sent = started.single().getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
    assertEquals(Links.REPORT, sent?.getStringExtra(Intent.EXTRA_TEXT))
  }
}
