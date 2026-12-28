/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.playback.ClipLibrary
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the lessons and the licences say comes from the app's files. */
class LessonsTest {
  private val assets = File(System.getProperty("assetsDir")!!)
  private val own = File("src/main/assets")
  private val library = ClipLibrary { File(assets, "clips/$it").readText() }

  @Test
  fun everyStepPlaysItsOwnClipsInOrder() {
    assertEquals(
        listOf(
            listOf("kick"),
            listOf("strong", "subtle"),
            listOf("constant", "changing"),
            listOf("low", "high", "sweep"),
            listOf("three_clicks")),
        Lesson.BASICS.steps.map { it.clips })
    assertEquals(
        listOf(listOf("button"), listOf("snow"), listOf("box"), listOf("oar")),
        Lesson.TIPS.steps.map { it.clips })
  }

  @Test
  fun theAppCarriesEveryClipAStepPlaysAndNoLessonClipIsLeftOut() {
    val known = (library.demos + library.lessons).map { it.id }.toSet()
    val played = Lesson.entries.flatMap { it.steps }.flatMap { it.clips }.toSet()
    assertTrue("$played", known.containsAll(played + TEST_TAP))
    assertTrue(played.containsAll(library.lessons.map { it.id }))
  }

  /** A library added later fails here until its text is among the licences. */
  @Test
  fun everyLibraryTheAppLinksHasItsTextAmongTheLicences() {
    val linked = System.getProperty("linked").orEmpty().split(",").filter { it.isNotEmpty() }
    assertTrue("$linked", linked.any { it.startsWith("io.socket:") })
    val named = Licence.all.flatMap { it.libraries }
    assertEquals(emptyList<String>(), linked.filter { one -> named.none(one::startsWith) })
    assertEquals("a text for nothing", emptyList<String>(), named.filter { name -> linked.none { it.startsWith(name) } })
  }

  @Test
  fun theLicencesAreShownFromTheFilesAsTheyAre() {
    // What the APK holds: the app's own assets and the copied ones.
    fun text(file: String) = listOf(own, assets).map { File(it, file) }.first { it.isFile }.readText()
    for (licence in Licence.all) assertTrue(licence.file, text(licence.file).length > 100)
    assertEquals(File("../../../LICENSE").readText(), text("LICENSE"))
    assertEquals(File("../../shared/clips/LICENSE.txt").readText(), text("clips/LICENSE.txt"))
    assertEquals(
        "every file of a library is shown",
        File(own, "licences").list()!!.map { "licences/$it" }.sorted(),
        Licence.all.map { it.file }.filter { it.startsWith("licences/") }.sorted())
  }
}
