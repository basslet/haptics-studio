/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

/** A computer that runs the desktop app. */
data class Computer(val name: String, val host: String, val port: Int)

/** Why a typed address is not taken. [FORM]: a URL, an IPv6 address, spaces. */
enum class AddressError {
  EMPTY,
  PORT,
  IPV4,
  FORM,
}

/** A typed address, taken or not. */
sealed interface Typed {
  data class Taken(val computer: Computer) : Typed

  data class Rejected(val reason: AddressError) : Typed
}

object Address {
  const val DESKTOP_PORT = 9999

  /** The intent extra that names the desktop's port; only debug builds take it. */
  const val PORT_EXTRA = "desktopPort"

  fun isPort(port: Int): Boolean = port in 1..65535

  fun defaultPort(extra: Int?, debuggable: Boolean): Int =
      extra?.takeIf { debuggable && isPort(it) } ?: DESKTOP_PORT

  /** A name or an IPv4 address, with or without `:port`. */
  fun parse(text: String, defaultPort: Int = DESKTOP_PORT): Typed {
    val typed = text.trim()
    // A URL is named for what it is, not for its colon.
    if ('/' in typed) return Typed.Rejected(AddressError.FORM)
    val parts = typed.split(':')
    val host = parts.first()
    if (host.isEmpty()) return Typed.Rejected(AddressError.EMPTY)
    if (parts.size > 2) return Typed.Rejected(AddressError.FORM)
    val port = if (parts.size == 2) parts[1].toIntOrNull()?.takeIf(::isPort) else defaultPort
    if (port == null) return Typed.Rejected(AddressError.PORT)
    return check(host)?.let { Typed.Rejected(it) } ?: Typed.Taken(Computer(host, host, port))
  }

  private val label = Regex("[A-Za-z0-9_]([A-Za-z0-9_-]{0,61}[A-Za-z0-9_])?")

  private fun check(host: String): AddressError? {
    if (host.all { it in "0123456789." }) {
      val numbers = host.split('.')
      val whole = numbers.size == 4 && numbers.all { (it.toIntOrNull() ?: 256) <= 255 }
      return if (whole) null else AddressError.IPV4
    }
    val labels = host.removeSuffix(".").split('.')
    return if (host.length <= 253 && labels.all(label::matches)) null else AddressError.FORM
  }
}
