/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio

import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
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
      press("200")
      press("Stop before each hit")
      press("200")
      press("Kick")
      // To the end, on the motor alone and as the ring.
      for (row in 0..1) {
        press("50", row)
        Thread.sleep(2000)
      }
      for (way in listOf(Way.ENVELOPE, Way.EXACT)) {
        if (named(way.label) == null) continue
        press(way.label)
        press("Once")
        forced += "${way.label}: an envelope"
      }
      // What is out of view is not in the tree.
      do {
        for (node in Ui.nodes(fresh = true, hidden = true).filter { it.isClickable }) click(node)
        val more =
            Ui.nodes().firstOrNull { AccessibilityAction.ACTION_SCROLL_FORWARD in it.actionList }
        val scrolled = more?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) == true
        Thread.sleep(500)
      } while (scrolled)
    }
    val log = Device.shell("logcat -d -v raw -s HapticTest").substringAfter("test $start")
    for (way in listOf("hits every 50 ms, ", "hits every 50 ms as the ring, ")) {
      val run = log.substringAfter("Kick, 20 $way").substringBefore("20 hits every")
      assertTrue("$way: no last hit in $log", "hit 20 " in run)
    }
    for (line in
        listOf("once", "in a loop") +
            HapticBench.PERIODS_MS.map { "hits every $it ms, " } +
            HapticBench.GAPS_MS.flatMap { listOf("$it ms at 0", "$it ms at 1") } +
            HapticBench.PERIODS_MS.map { "hits every $it ms as the ring, " } +
            forced +
            "with stop before" +
            "no stop before" +
            "hit 1 ") {
      assertTrue("no \"$line\" in $log", line in log)
    }
  }

  private fun named(text: String, row: Int = 0) =
      Ui.nodes(hidden = true).filter { it.text?.toString() == text }.getOrNull(row)

  private fun press(text: String, row: Int = 0) {
    var node = named(text, row)!!
    while (!node.isClickable) node = node.parent
    click(node)
  }

  private fun click(node: AccessibilityNodeInfo) {
    node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    Thread.sleep(300)
  }
}
