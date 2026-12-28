/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AddressTest {
  @Test
  fun takesANameOrAnIpv4AddressWithOrWithoutAPort() {
    val taken =
        listOf(
            Triple("192.168.1.20", "192.168.1.20", 9999),
            Triple(" 10.0.0.1:19130 ", "10.0.0.1", 19130),
            Triple("studio", "studio", 9999),
            Triple("My-Mac.local", "My-Mac.local", 9999),
            Triple("my_pc.local.:80", "my_pc.local.", 80),
            Triple("example.com", "example.com", 9999),
        )
    for ((text, host, port) in taken) {
      assertEquals(text, Typed.Taken(Computer(host, host, port)), Address.parse(text))
    }
  }

  @Test
  fun rejectsTheRestWithAReason() {
    val rejected =
        mapOf(
            "" to AddressError.EMPTY,
            ":80" to AddressError.EMPTY,
            "studio:0" to AddressError.PORT,
            "studio:70000" to AddressError.PORT,
            "studio:x" to AddressError.PORT,
            "300.1.1.1" to AddressError.IPV4,
            "1.2.3" to AddressError.IPV4,
            "12345" to AddressError.IPV4,
            "http://studio" to AddressError.FORM,
            "fe80::1" to AddressError.FORM,
            "my mac" to AddressError.FORM,
            "-a" to AddressError.FORM,
            "a..local" to AddressError.FORM,
            "user@studio" to AddressError.FORM,
        )
    for ((text, reason) in rejected) {
      assertEquals(text, Typed.Rejected(reason), Address.parse(text))
    }
  }

  @Test
  fun onlyADebugBuildTakesThePortItIsStartedWith() {
    assertEquals(19130, Address.defaultPort(19130, debuggable = true))
    assertEquals(9999, Address.defaultPort(19130, debuggable = false))
    assertEquals(9999, Address.defaultPort(0, debuggable = true))
    assertEquals(9999, Address.defaultPort(null, debuggable = true))
  }

  @Test
  fun readsTheDesktopsAnnouncement() {
    assertEquals(
        Computer("studio.local", "192.168.1.2", 9999),
        announced("""{"hostname":"studio.local","port":9999}""", "192.168.1.2"))
    val wrong =
        listOf(
            "",
            "[]",
            """{"hostname":"","port":1}""",
            """{"hostname":"a","port":0}""",
            """{"hostname":"a","port":"9999"}""",
            """{"hostname":"${"a".repeat(Limits.TEXT)}","port":1}""",
        )
    for (data in wrong) assertNull(data, announced(data, "h"))
  }
}
