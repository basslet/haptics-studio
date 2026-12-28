/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.playback.Device
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The cache with the phone's own reader. */
class SoundReaderTest {
  @Test
  fun onlyASoundTheReaderOpensIsKept() {
    val folder = File(Device.context.cacheDir, "reader")
    val cache = ClipCache(folder)
    val sound = Device.context.assets.open("clips/box.wav").use { it.readBytes() }
    val kept = cache.store(sound, null)
    assertNotNull(kept)
    assertNull(cache.store("not a sound".toByteArray(), kept))
    assertEquals(listOf(kept!!.name), folder.list()!!.toList())
    cache.clear()
  }
}
