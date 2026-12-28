/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.playback.Device
import org.junit.rules.ExternalResource

/** For the tests of the phone's layout: on an unfolded phone they run at the size of the design. */
class PhoneScreen : ExternalResource() {
  private val wide
    get() = Device.context.resources.configuration.smallestScreenWidthDp >= 600

  private var set = false

  override fun before() {
    set = wide
    if (set) {
      Device.shell("wm density 320")
      Device.shell("wm size 780x1688")
      Thread.sleep(1500)
    }
  }

  override fun after() {
    if (set) {
      Device.shell("wm size reset")
      Device.shell("wm density reset")
    }
  }
}

/** Sets a setting of the device for [run], and then puts back what was there. */
fun setting(table: String, name: String, value: String, run: () -> Unit) {
  val before = Device.shell("settings get $table $name").trim()
  try {
    Device.shell("settings put $table $name $value")
    run()
  } finally {
    // A running app is not told of a deleted scale and keeps the last one: say 1 first.
    if (before == "null" && name == "animator_duration_scale") {
      Device.shell("settings put $table $name 1")
    }
    if (before == "null") Device.shell("settings delete $table $name")
    else Device.shell("settings put $table $name $before")
  }
}

/** Turns the device, as a hand would, and puts it back. */
fun turned(run: () -> Unit) =
    setting("system", "accelerometer_rotation", "0") {
      setting("system", "user_rotation", "1") {
        Thread.sleep(2000)
        run()
      }
    }

/** A screen of [width] by [height] dp, at the size text is set to. */
fun atSize(width: Int, height: Int, fontScale: Float = 1f, run: () -> Unit) {
  setting("system", "font_scale", "$fontScale") {
    try {
      Device.shell("wm density 320")
      Device.shell("wm size ${2 * width}x${2 * height}")
      Thread.sleep(1500)
      run()
    } finally {
      Device.shell("wm size reset")
      Device.shell("wm density reset")
    }
  }
  Thread.sleep(1500)
}
