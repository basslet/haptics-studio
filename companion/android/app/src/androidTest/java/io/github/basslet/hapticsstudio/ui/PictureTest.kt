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
      picture("Simpler-Android", "clip" to "rowing", "phone" to "OLD", open = sheet("simpler"))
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
  }

  private companion object {
    const val FOLDER = "/data/local/tmp/pictures"
  }
}
