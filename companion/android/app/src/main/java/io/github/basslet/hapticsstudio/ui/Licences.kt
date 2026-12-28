/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

/** A list item, a copyright notice or a rule of dashes, which begins a line of its own. */
private val OWN_LINE =
    Regex("""^\s*((\([a-z]\)|\d+[.)]|[A-Z]\.)\s|Copyright (\(c\)|[0-9{])|-+\s*$)""")

/** As deep as only a centred heading stands. */
private val CENTRED = " ".repeat(16)

/** Whether [line] only stands below [above] because the file is wrapped there. */
private fun continues(above: String, line: String): Boolean {
  if (above.isBlank() || line.isBlank()) return false
  if (listOf(above, line).any { it.startsWith(CENTRED) || it.all { c -> c == '-' } }) return false
  // Wrapped: the next word would have made it long. A longer line was never wrapped.
  val withNextWord = above.length + 1 + line.trim().substringBefore(' ').length
  return above.length <= 90 && withNextWord > 58 && !OWN_LINE.containsMatchIn(line)
}

/** [text] with the lines of each paragraph joined, as a phone shows it. No word changes. */
fun unwrapped(text: String): String {
  val lines = text.lines()
  return lines.zipWithNext().fold(lines.first()) { shown, (above, line) ->
    if (continues(above, line)) "${shown.trimEnd()} ${line.trim()}" else "$shown\n$line"
  }
}

/**
 * A licence text the app carries as an asset [file]. [libraries] are the beginnings of the
 * "group:name" of what the app links under it, which a test holds against the list of dependencies.
 */
data class Licence(val name: String, val file: String, val libraries: List<String> = emptyList()) {
  companion object {
    private fun library(name: String, file: String, vararg libraries: String) =
        Licence(name, "licences/$file.txt", libraries.toList())

    val all =
        listOf(
            Licence("Haptics Studio", "LICENSE"),
            Licence("Demo and lesson clips", "clips/LICENSE.txt"),
            // Built from the submodule, so no dependency of the app names it.
            Licence("Haptics SDK", "licences/haptics-sdk.txt"),
            Licence("Inter", "OFL.txt"),
            library("AndroidX and Jetpack Compose", "androidx", "androidx."),
            library("Kotlin", "kotlin", "org.jetbrains.kotlin:"),
            library("Kotlin coroutines", "kotlinx-coroutines", "org.jetbrains.kotlinx:kotlinx-coroutines"),
            library("JetBrains annotations", "jetbrains-annotations", "org.jetbrains:annotations"),
            library("Socket.IO client", "socket.io-client-java", "io.socket:socket.io-client"),
            library("Engine.IO client", "engine.io-client-java", "io.socket:engine.io-client"),
            library("OkHttp", "okhttp", "com.squareup.okhttp3:"),
            library("Okio", "okio", "com.squareup.okio:"),
            library("Guava ListenableFuture", "guava", "com.google.guava:listenablefuture"),
        )
  }
}
