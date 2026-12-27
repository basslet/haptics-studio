/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The licences as they are shown, over every file the app ships. */
class LicenceTextTest {
  private val folders =
      listOf(File("src/main/assets"), File(System.getProperty("assetsDir")!!))

  private fun text(file: String) =
      folders.map { File(it, file) }.first { it.isFile }.readText()

  private fun shown(file: String) = unwrapped(text(file)).lines()

  private fun words(text: String) = text.split(Regex("\\s+")).filter { it.isNotEmpty() }

  @Test
  fun noWordOfAnyLicenceChanges() {
    for (licence in Licence.all) {
      assertEquals(licence.file, words(text(licence.file)), words(unwrapped(text(licence.file))))
    }
  }

  @Test
  fun aParagraphIsOneLine() {
    val mit = shown("LICENSE")
    assertTrue(mit.any { it.startsWith("Permission is hereby") && it.endsWith("following conditions:") })
    assertTrue(mit.any { it.startsWith("THE SOFTWARE IS") && it.endsWith("SOFTWARE.") })
    val apache = shown("licences/androidx.txt")
    assertTrue(apache.any { it.startsWith("      \"Legal Entity\"") && it.endsWith("of such entity.") })
    assertTrue(apache.any { it.startsWith("      (a) You must") && it.endsWith("this License; and") })
    val font = shown("OFL.txt")
    assertTrue(font.any { it.startsWith("The OFL allows") && it.endsWith("or their derivatives.") })
    assertTrue(font.any { it.startsWith("3) No Modified") && it.endsWith("presented to the users.") })
    val clips = shown("clips/LICENSE.txt")
    assertTrue(clips.any { it.startsWith("Licensed under") && it.endsWith("by/4.0/.") })
  }

  @Test
  fun headingsListItemsAndCopyrightLinesStayOnTheirOwn() {
    fun own(file: String, vararg lines: String) {
      val there = shown(file).map { it.trim() }
      for (line in lines) assertTrue("$file: $line", line in there)
    }
    own("LICENSE", "MIT License", "Copyright (c) Meta Platforms, Inc. and affiliates.")
    own(
        "licences/androidx.txt",
        "Apache License",
        "Version 2.0, January 2004",
        "http://www.apache.org/licenses/",
        "1. Definitions.",
        "END OF TERMS AND CONDITIONS")
    own("licences/socket.io-client-java.txt", "The MIT License (MIT)", "Copyright (c) 2013 Naoyuki Kanezawa")
    own(
        "OFL.txt",
        "SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007",
        "PREAMBLE",
        "DEFINITIONS",
        "PERMISSION AND CONDITIONS")
    own(
        "clips/LICENSE.txt",
        "License for Meta XR Haptics Studio Haptic Packs",
        "Copyright (c) 2015, Oculus VR, LLC. All rights reserved.")
    val clips = shown("clips/LICENSE.txt")
    for (item in listOf("A. ", "B. ", "C. ")) assertEquals(item, 1, clips.count { it.startsWith(item) })
  }
}
