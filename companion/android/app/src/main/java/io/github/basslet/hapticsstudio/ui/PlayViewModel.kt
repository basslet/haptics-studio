/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import io.github.basslet.hapticsstudio.playback.ClipLibrary
import io.github.basslet.hapticsstudio.playback.Player
import io.github.basslet.hapticsstudio.playback.SystemMotor
import io.github.basslet.hapticsstudio.playback.SystemSound

/**
 * Owns the [PlayModel] with its motor and sound. A turned or folded phone keeps it; it closes them
 * when the screen goes for good.
 */
class PlayViewModel(application: Application) : AndroidViewModel(application) {
  private val sound = SystemSound(application)
  private val preferences = application.getSharedPreferences("play", Context.MODE_PRIVATE)
  private val main = Handler(Looper.getMainLooper())

  private val app = application.getSharedPreferences("app", Context.MODE_PRIVATE)

  private val library = ClipLibrary(application.assets)

  val model =
      PlayModel(
          Player(SystemMotor(application), sound),
          SimplerPhones({ preferences.getString(it, null) }) { key, value ->
            preferences.edit { if (value == null) remove(key) else putString(key, value) }
          },
          listOf(ClipSection(null, library.demos)),
          SystemClock::uptimeMillis,
      ) { ms, then ->
        main.postDelayed(then, ms.toLong())
      }
          .also {
            it.library = library.demos + library.lessons
            it.doubleTapMs = ViewConfiguration.getDoubleTapTimeout().toLong()
          }

  val welcome =
      Welcome(
          app.all["welcomed"] as? Boolean ?: false,
          { app.edit { putBoolean("welcomed", true) } },
          model)

  override fun onCleared() {
    model.player.close()
    sound.close()
  }
}
