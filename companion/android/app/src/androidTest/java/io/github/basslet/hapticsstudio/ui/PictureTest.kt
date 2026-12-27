/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.playback.Device
import org.junit.Test

/**
 * A picture of every state, named like its mockup, in [FOLDER] on the device, for a person to
 * compare. Nothing runs in them: the clock of the ring stands still.
 */
class PictureTest {
  private fun picture(name: String, vararg extras: Pair<String, Any>, open: () -> Unit = {}) =
      Ui.play(*extras) {
        open()
        Thread.sleep(1000)
        Device.shell("screencap -p $FOLDER/$name.png")
      }

  private fun sheet(tag: String): () -> Unit = {
    Ui.activate(tag)
    Ui.node("done")
  }

  @Test
  fun phone() {
    Device.shell("mkdir -p $FOLDER")
    atSize(390, 844) {
      picture("Play-OneShot", "clip" to "mallet", "elapsedMs" to 900)
      picture("Play-Hold", "clip" to "gear", "mode" to "HOLD")
      picture("Play-Loop", "clip" to "kick", "mode" to "LOOP")
      picture("Play-Scroll", "clip" to "switch", "mode" to "SCROLL")
      picture("Play-Scrolling", "clip" to "switch", "mode" to "SCROLL", "gripDeg" to 330, "gapMs" to 120)
      picture("Play-Clips", "clip" to "kick", open = sheet("clipName"))
      picture("Play-Simpler", "clip" to "mallet", "phone" to "BUDGET")
      picture("Play-NoHaptics", "clip" to "gear", "noHaptics" to true)
      picture("Play-VolumeOff", "clip" to "snow_step", "volumeOff" to true)
      for ((name, clip) in listOf("Short" to "toggle", "Long" to "engine")) {
        picture(name, "testClips" to true, "clip" to clip)
      }
      picture("Short-Playing", "testClips" to true, "clip" to "toggle", "elapsedMs" to 120)
      picture("Short-Loop", "testClips" to true, "clip" to "toggle", "mode" to "LOOP")
      picture("Long-Playing", "testClips" to true, "clip" to "engine", "elapsedMs" to 12400)
      picture("Long-Stop", "testClips" to true, "clip" to "engine", "elapsedMs" to 12400, "halt" to true)
      picture("Simpler", "clip" to "rowing", open = sheet("simpler"))
      picture("Simpler-2", "clip" to "rowing", "phone" to "BUDGET") {
        sheet("simpler")()
        // As in the mockup: changed, so that Reset is there.
        Ui.activate("method.ONOFF")
        Ui.node("reset")
      }
      picture(
          "Simpler-Android", "clip" to "rowing", "phone" to "OLD",
          open = sheet("simpler"))
    }
  }

  private fun wayIn(vararg then: String): () -> Unit = {
    Ui.activate("connect")
    then.forEach(Ui::activate)
  }

  private fun arrived(tag: String, first: () -> Unit = {}): () -> Unit = {
    first()
    Ui.node(tag)
  }

  @Test
  fun firstStartAndConnecting() {
    Device.shell("mkdir -p $FOLDER")
    atSize(390, 844) {
      picture("Start", "welcomed" to false)
      picture("Start-VolumeOff", "welcomed" to false, "volumeOff" to true)
      picture("Start-Pressed", "welcomed" to false) {
        Ui.activate("play")
        Ui.reads("welcome.next", "Continue")
      }
      picture("Start-Choose", "welcomed" to false, open = arrived("welcome.demos") { Ui.activate("welcome.next") })
      picture("Connect-IntroAndroid", open = arrived("continue", wayIn()))
      picture("Connect-Find", open = arrived("computer.MacBook Pro", wayIn("continue")))
      picture("Connect-None", "desktop" to "nothing", open = arrived("lookAgain", wayIn("continue")))
      picture("Connect-Code") {
        wayIn("continue", "computer.MacBook Pro")()
        Ui.type("code", "4827")
      }
      picture("Connect-Address") {
        wayIn("continue", "type")()
        Ui.type("address", "192.168.1.20")
      }
      picture("Connect-Refused", "desktop" to "refused", open = arrived("openSettings", wayIn("continue", "computer.MacBook Pro")))
    }
  }

  @Test
  fun pairedPlay() {
    Device.shell("mkdir -p $FOLDER")
    val there = { Ui.reads("length", "updated") }
    atSize(390, 844) {
      picture("Paired-Play", "desktop" to "paired", open = there)
      picture("Paired-Clips", "desktop" to "paired") {
        there()
        sheet("clipName")()
      }
      picture("Paired-Link", "desktop" to "paired") {
        there()
        Ui.activate("connect")
        Ui.node("panel")
      }
      picture("Paired-Empty", "desktop" to "empty", open = { Ui.reads("length", "no haptics yet") })
      picture("Paired-Old", "desktop" to "older", open = there)
      picture("Paired-Lost", "desktop" to "lost", open = arrived("note"))
      picture("Paired-LinkLost", "desktop" to "lost") {
        Ui.node("note")
        Ui.activate("connect")
        Ui.node("panel")
      }
    }
  }

  private fun then(vararg tags: String): () -> Unit = { tags.forEach(Ui::activate) }

  /** To the step [number] of [lesson]. */
  private fun step(lesson: String, number: Int): () -> Unit = {
    Ui.activate("tab.learn")
    Ui.activate("learn.$lesson")
    // Each step is waited for: a second tap on the one before adds nothing.
    for (at in 2..number) {
      Ui.activate("next")
      Device.until("step $at", 10_000) { Ui.nodes().any { it.text?.startsWith("$at of ") == true } }
    }
  }

  @Test
  fun learn() {
    Device.shell("mkdir -p $FOLDER")
    atSize(390, 844) {
      picture("Learn", open = then("tab.learn"))
      "abcde".forEachIndexed { i, letter -> picture("Learn-1$letter", open = step("basics", i + 1)) }
      "abcd".forEachIndexed { i, letter -> picture("Learn-2$letter", open = step("tips", i + 1)) }
      picture("Learn-3", open = then("tab.learn", "learn.own"))
      picture("Learn-NoFrequency", "noFrequency" to true, open = step("basics", 4))
      picture("Learn-NoHaptics", "noHaptics" to true, open = step("basics", 2))
    }
  }

  @Test
  fun settingsAndThisPhone() {
    Device.shell("mkdir -p $FOLDER")
    atSize(390, 844) {
      picture("Settings", open = then("tab.settings"))
      picture("Settings-Paired", "desktop" to "paired") {
        Ui.reads("connect", "MacBook Pro")
        Ui.activate("tab.settings")
      }
      picture("Settings-Licences", open = then("tab.settings", "licences"))
      picture("Phone-Android", "madeUpPhone" to true, open = then("tab.settings", "thisPhone"))
      // What this device itself reports.
      picture("Phone-Device", open = then("tab.settings", "thisPhone"))
      picture("Phone-NoHaptics", "noHaptics" to true, open = then("tab.settings", "thisPhone"))
    }
  }

  @Test
  fun unfolded() {
    Device.shell("mkdir -p $FOLDER")
    atSize(841, 701) { picture("Fold", "clip" to "gear", "mode" to "LOOP") }
  }

  @Test
  fun largestText() {
    Device.shell("mkdir -p $FOLDER")
    atSize(390, 844, 2f) { picture("LargeText", "clip" to "kick", "mode" to "LOOP") }
    // The longest captions on the narrowest buttons; a caption is not in the tree a test reads.
    atSize(320, 1100, 2f) {
      picture("LargeText-Captions", open = step("basics", 3))
      picture("LargeText-ThreeClicks", open = step("basics", 5))
    }
  }

  private companion object {
    const val FOLDER = "/data/local/tmp/pictures"
  }
}
