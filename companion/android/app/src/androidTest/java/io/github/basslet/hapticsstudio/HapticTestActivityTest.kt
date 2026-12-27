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
    var forced = emptyList<String>()
    Log.i("HapticTest", "test $start")
    ActivityScenario.launch(HapticTestActivity::class.java).use {
      Device.until("the buttons") { Ui.nodes(hidden = true).any { it.isClickable } }
      for (node in Ui.nodes(hidden = true).filter { it.isClickable }) {
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        Thread.sleep(300)
      }
      // The loop switched the stop off after the hits.
      press("200")
      press("Kick")
      if (says(Way.ENVELOPE.label)) {
        press(Way.ENVELOPE.label)
        press("Once")
        forced = listOf("Envelope: an envelope")
      }
    }
    val log = Device.shell("logcat -d -v raw -s HapticTest").substringAfter("test $start")
    for (line in
        listOf("once", "in a loop") +
            HapticBench.PERIODS_MS.map { "hits every $it ms" } +
            HapticBench.GAPS_MS.flatMap { listOf("$it ms at 0", "$it ms at 1") } +
            HapticBench.PERIODS_MS.map { "hits every $it ms as the ring, " } +
            forced +
            "with stop before" +
            "no stop before" +
            "hit 1 ") {
      assertTrue("no \"$line\" in $log", line in log)
    }
  }

  private fun named(text: String) =
      Ui.nodes(hidden = true).firstOrNull { it.text?.toString() == text }

  private fun says(text: String) = named(text) != null

  private fun press(text: String) {
    var node = named(text)!!
    while (!node.isClickable) node = node.parent
    node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    Thread.sleep(300)
  }
}
