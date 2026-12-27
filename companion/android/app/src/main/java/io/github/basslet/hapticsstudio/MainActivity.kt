/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import io.github.basslet.hapticsstudio.desktop.DesktopModel
import io.github.basslet.hapticsstudio.ui.AppShell
import io.github.basslet.hapticsstudio.ui.PlayViewModel
import io.github.basslet.hapticsstudio.ui.StartScreens
import io.github.basslet.hapticsstudio.ui.launch
import io.github.basslet.hapticsstudio.ui.leave
import io.github.basslet.hapticsstudio.ui.theme.HapticsStudioTheme

/** From this shorter side on, in dp, a screen is an unfolded phone. */
const val WIDE_FROM_DP = 600

class MainActivity : ComponentActivity() {
  private val play: PlayViewModel by viewModels()
  private val link: DesktopModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Light icons: the app is dark in light mode too.
    val bars = SystemBarStyle.dark(Color.TRANSPARENT)
    enableEdgeToEdge(bars, bars)
    upright()
    val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    val extras = intent.extras
    val pairing = link.join(play.model)
    if (savedInstanceState == null && debuggable && extras != null) {
      // Before the other arguments, which may open a clip.
      if (extras.getBoolean("welcomed")) {
        play.welcome.next()
        play.welcome.done()
      }
      play.model.launch(extras)
    }
    setContent {
      HapticsStudioTheme {
        if (play.welcome.screen == null) AppShell(play.model, pairing, link.desktop, play.welcome::again)
        else StartScreens(play.model, play.welcome)
      }
    }
  }

  // The design keeps every phone but an unfolded one upright; wide screens decide for themselves.
  @SuppressLint("SourceLockedOrientationActivity")
  private fun upright() {
    requestedOrientation =
        if (resources.configuration.smallestScreenWidthDp < WIDE_FROM_DP) {
          ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
          ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
  }

  /** Leaving the app leaves Play; turning and folding do not. */
  override fun onStop() {
    super.onStop()
    if (!isChangingConfigurations) play.model.leave()
  }
}
