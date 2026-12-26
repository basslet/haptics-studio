/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.basslet.hapticsstudio.playback.SystemMotor
import io.github.basslet.hapticsstudio.ui.Pairing
import io.github.basslet.hapticsstudio.ui.PlayModel
import io.github.basslet.hapticsstudio.ui.words
import java.io.File
import java.util.UUID

/** What the desktop learns about the phone. The id is random, made once and kept. */
internal fun phoneQuery(context: Context, settings: String = "device"): Map<String, String> {
  val preferences = context.getSharedPreferences(settings, Context.MODE_PRIVATE)
  val id = preferences.all["deviceId"] as? String ?: UUID.randomUUID().toString()
  preferences.edit { putString("deviceId", id) }
  return mapOf(
      "deviceId" to id,
      "name" to "${Build.MANUFACTURER} ${Build.MODEL}",
      "model" to Build.MODEL,
      "version" to "1.0.0",
      "protocol" to "2",
  )
}

/** The paired computer in the app's preferences. */
private fun pairedComputer(context: Context): PairedComputer {
  val preferences = context.getSharedPreferences("computer", Context.MODE_PRIVATE)
  return PairedComputer({ preferences.all[it] }) { values ->
    preferences.edit {
      for ((name, value) in values) {
        when (value) {
          is String -> putString(name, value)
          is Int -> putInt(name, value)
          is Boolean -> putBoolean(name, value)
          else -> remove(name)
        }
      }
    }
  }
}

/**
 * The one [Desktop] of the app, with the network and what wakes it. It lives as long as its
 * activity, which hands it the intent's extras. A phone that was paired connects at once.
 */
class DesktopModel(application: Application, extras: SavedStateHandle) :
    AndroidViewModel(application) {
  private val main = Handler(Looper.getMainLooper())
  private val post: (() -> Unit) -> Unit = { main.post(it) }
  private val query = phoneQuery(application)
  private val isDebuggable = application.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

  /** In a test of the screens: no network is touched. */
  private val madeUp =
      if (isDebuggable && extras.get<Boolean>("uiTest") == true) {
        DebugDesktop(extras.get<String>("desktop") ?: "new", application.assets) { ms, then ->
          main.postDelayed(then, ms.toLong())
        }
      } else {
        null
      }

  val desktop =
      Desktop(
          finder = madeUp ?: UdpFinder(application, post),
          cache = ClipCache(File(application.cacheDir, "project")),
          makeLink = { madeUp?.link() ?: SocketLink(it, query, post) },
          isRefused = { madeUp?.isRefused == true },
          // The last change of a made-up desktop is a few seconds old.
          now = { System.currentTimeMillis() - if (madeUp == null) 0 else 4000 },
          defaultPort =
              // Read as anything: any app can start this one with an extra of any type.
              Address.defaultPort(extras.get<Any>(Address.PORT_EXTRA) as? Int, isDebuggable),
          memory = pairedComputer(application),
          wantsEnvelopes = SystemMotor(application).hasFrequency,
      )

  /** The desktop joined to Play; both live as long as the activity. */
  private var pairing: Pairing? = null

  fun join(model: PlayModel): Pairing =
      pairing
          ?: Pairing(
                  desktop,
                  model,
                  { ms, then -> main.postDelayed(then, ms.toLong()) },
                  { announce(it.words(getApplication<Application>().resources)) })
              .also {
                pairing = it
                it.watch(viewModelScope, post)
                it.show()
              }

  private val accessibility = application.getSystemService(AccessibilityManager::class.java)

  // Said once, whatever is on the screen; a live region would be read again where it stands.
  @Suppress("DEPRECATION")
  private fun announce(words: String) {
    if (!accessibility.isEnabled) return
    val event = AccessibilityEvent(AccessibilityEvent.TYPE_ANNOUNCEMENT)
    event.text.add(words)
    event.packageName = getApplication<Application>().packageName
    event.className = javaClass.name
    accessibility.sendAccessibilityEvent(event)
  }

  private val front =
      object : Application.ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) {
          desktop.wake()
          pairing?.connect?.foreground()
        }

        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit

        override fun onActivityResumed(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivityStopped(activity: Activity) {
          if (!activity.isChangingConfigurations) pairing?.connect?.background()
        }

        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
      }

  private val connectivity = application.getSystemService(ConnectivityManager::class.java)
  private val network =
      object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = desktop.wake()
      }

  init {
    application.registerActivityLifecycleCallbacks(front)
    connectivity.registerDefaultNetworkCallback(network, main)
    desktop.resume()
    if (madeUp?.isPaired == true && desktop.state.value == ConnectionState.Idle) {
      desktop.connect(madeUp.computer)
    }
  }

  override fun onCleared() {
    getApplication<Application>().unregisterActivityLifecycleCallbacks(front)
    connectivity.unregisterNetworkCallback(network)
    // Not `disconnect`: the next start connects again.
    desktop.cancel()
  }
}
