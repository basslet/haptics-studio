/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio

import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import io.github.basslet.hapticsstudio.playback.Device
import io.github.basslet.hapticsstudio.ui.Ui
import org.junit.Assert.assertTrue
import org.junit.Test

/** The screen that only debug builds have. What it plays is felt on a phone only. */
class HapticTestActivityTest {
  @Test
  fun everyButtonWritesWhatItPlaysToTheLog() {
    val start = System.currentTimeMillis()
    Log.i("HapticTest", "test $start")
    ActivityScenario.launch(HapticTestActivity::class.java).use {
      Device.until("the buttons") { Ui.nodes(hidden = true).any { it.isClickable } }
      for (node in Ui.nodes(hidden = true).filter { it.isClickable }) {
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        Thread.sleep(300)
      }
    }
    val log = Device.shell("logcat -d -v raw -s HapticTest").substringAfter("test $start")
    for (line in
        listOf("once", "in a loop") +
            HapticBench.PERIODS_MS.map { "hits every $it ms" } +
            HapticBench.GAPS_MS.flatMap { listOf("$it ms at 0", "$it ms at 1") } +
            "hit 1 ") {
      assertTrue("no \"$line\" in $log", line in log)
    }
  }
}
