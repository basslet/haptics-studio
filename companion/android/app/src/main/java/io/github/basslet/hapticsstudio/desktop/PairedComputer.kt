/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

/**
 * The computer this phone was paired with, by its address and name and nothing else, and whether
 * the person ended the connection to it. [read] gives what is kept under a name, [write] keeps all
 * values at once and removes a `null` one. What is of another kind counts as not kept.
 */
class PairedComputer(
    private val read: (String) -> Any?,
    private val write: (Map<String, Any?>) -> Unit,
) {
  var computer: Computer?
    get() {
      val name = text("name") ?: return null
      val host = text("host") ?: return null
      val port = (read("port") as? Int)?.takeIf(Address::isPort) ?: return null
      return Computer(name, host, port)
    }
    set(value) = write(mapOf("name" to value?.name, "host" to value?.host, "port" to value?.port))

  /** By the person: then the app does not connect by itself. */
  var isOff: Boolean
    get() = read("disconnected") as? Boolean ?: false
    set(value) = write(mapOf("disconnected" to value))

  private fun text(name: String) = (read(name) as? String)?.takeIf { it.isNotEmpty() }
}
