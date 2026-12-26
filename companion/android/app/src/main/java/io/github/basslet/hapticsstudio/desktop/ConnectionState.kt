/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

/** Where the connection to the desktop stands. One value, so no two can be true at once. */
sealed interface ConnectionState {
  /** A state about one computer. */
  sealed interface About : ConnectionState {
    val computer: Computer
  }

  /** Not connected. */
  data object Idle : ConnectionState

  /** Looking, with the computers found so far. */
  data class Looking(val computers: List<Computer>) : ConnectionState

  data class Connecting(override val computer: Computer) : About

  data class CodeAsked(override val computer: Computer) : About

  data class CodeWrong(override val computer: Computer) : About

  data class Connected(override val computer: Computer) : About

  /** Connected to a desktop that lacks `protocol=2`. */
  data class Older(override val computer: Computer) : About

  /** The connection dropped; the app tries again by itself. */
  data class Lost(override val computer: Computer) : About

  /** The system does not let the app use the local network. */
  data class Refused(override val computer: Computer) : About

  data class Unreachable(override val computer: Computer) : About

  /** By the person. */
  data class Disconnected(override val computer: Computer) : About

  val isConnected: Boolean
    get() = this is Connected || this is Older
}

/** Where one clip stands on its way to the phone. */
enum class ClipLoading {
  LOADING,
  LOADED,
  NO_SOUND,

  /** A piece or an edit could not be loaded; an older version may still play. */
  FAILED,
}
