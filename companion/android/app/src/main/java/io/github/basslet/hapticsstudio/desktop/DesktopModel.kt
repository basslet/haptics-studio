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
import androidx.lifecycle.SavedStateHandle
import java.io.File
import java.util.UUID

/** What the desktop learns about the phone. The id is random, made once and kept. */
internal fun phoneQuery(context: Context, settings: String = "device"): Map<String, String> {
  val preferences = context.getSharedPreferences(settings, Context.MODE_PRIVATE)
  val id = preferences.getString("deviceId", null) ?: UUID.randomUUID().toString()
  preferences.edit { putString("deviceId", id) }
  return mapOf(
      "deviceId" to id,
      "name" to "${Build.MANUFACTURER} ${Build.MODEL}",
      "model" to Build.MODEL,
      "version" to "1.0.0",
      "protocol" to "2",
  )
}

/**
 * [Desktop] with the network, and what wakes it. It lives as long as its activity, which hands it
 * the intent's extras.
 */
class DesktopModel(application: Application, extras: SavedStateHandle) :
    AndroidViewModel(application) {
  private val main = Handler(Looper.getMainLooper())
  private val post: (() -> Unit) -> Unit = { main.post(it) }
  private val query = phoneQuery(application)

  val desktop =
      Desktop(
          finder = UdpFinder(application, post),
          cache = ClipCache(File(application.cacheDir, "project")),
          makeLink = { SocketLink(it, query, post) },
          defaultPort =
              Address.defaultPort(
                  extras.get<Int>(Address.PORT_EXTRA),
                  application.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
              ),
      )

  private val front =
      object : Application.ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) = desktop.wake()

        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit

        override fun onActivityResumed(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivityStopped(activity: Activity) = Unit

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
  }

  override fun onCleared() {
    getApplication<Application>().unregisterActivityLifecycleCallbacks(front)
    connectivity.unregisterNetworkCallback(network)
    desktop.disconnect()
  }
}
