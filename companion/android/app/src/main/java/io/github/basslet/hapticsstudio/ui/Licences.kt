/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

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
