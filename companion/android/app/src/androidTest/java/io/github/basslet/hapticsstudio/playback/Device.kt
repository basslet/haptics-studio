/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.basslet.hapticsstudio.MainActivity

/** What the tests on a device share. */
object Device {
  private val instrumentation = InstrumentationRegistry.getInstrumentation()

  val context: Context
    get() = instrumentation.targetContext

  fun <T> onMain(run: () -> T): T {
    var result: Result<T>? = null
    instrumentation.runOnMainSync { result = runCatching(run) }
    return result!!.getOrThrow()
  }

  fun shell(command: String): String =
      ParcelFileDescriptor.AutoCloseInputStream(
              instrumentation.uiAutomation.executeShellCommand(command))
          .bufferedReader()
          .use { it.readText() }

  /** The system only takes the vibrations of an app in the foreground. */
  fun inForeground(run: (ActivityScenario<MainActivity>) -> Unit) =
      ActivityScenario.launch(MainActivity::class.java).use(run)

  fun until(what: String, ms: Long = 5000, done: () -> Boolean) {
    val end = System.currentTimeMillis() + ms
    while (!done()) {
      check(System.currentTimeMillis() < end) { "waited for $what" }
      Thread.sleep(20)
      // What the main thread wrote is seen after it has been waited for.
      onMain {}
    }
  }
}
