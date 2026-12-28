/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import java.io.IOException
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val OPEN = """0{"sid":"a","upgrades":[],"pingInterval":25000,"pingTimeout":20000}"""
private const val CONNECTED = """40{"sid":"b"}"""
private const val GRANTED = """42["auth_granted"]"""
private const val WEBSOCKET_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

/** Sends [frames], a `String` as text and a `ByteArray` as binary, to the one who connects. */
private class BadDesktop(private val frames: List<Any>) : AutoCloseable {
  private val server = ServerSocket(0)
  private var client: Socket? = null
  val port = server.localPort

  init {
    thread {
      try {
        val socket = server.accept().also { client = it }
        val input = socket.getInputStream().bufferedReader()
        var key = ""
        while (true) {
          val line = input.readLine() ?: return@thread
          if (line.isEmpty()) break
          if (line.startsWith("Sec-WebSocket-Key:", true)) key = line.substringAfter(':').trim()
        }
        val output = socket.getOutputStream()
        val accept =
            Base64.getEncoder()
                .encodeToString(
                    MessageDigest.getInstance("SHA-1")
                        .digest((key + WEBSOCKET_GUID).toByteArray()))
        output.write(
            ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n" +
                    "Connection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n")
                .toByteArray())
        frames.forEach { send(output, it) }
      } catch (e: IOException) {
        // The app ends the connection while it is written to.
      }
    }
  }

  private fun send(output: OutputStream, frame: Any) {
    val bytes = if (frame is String) frame.toByteArray() else frame as ByteArray
    output.write(if (frame is String) 0x81 else 0x82)
    val length = bytes.size.toLong()
    val more =
        when {
          length < 126 -> 0
          length < 65536 -> 2
          else -> 8
        }
    output.write(if (more == 0) bytes.size else if (more == 2) 126 else 127)
    for (i in more - 1 downTo 0) output.write((length shr (8 * i)).toInt() and 0xFF)
    output.write(bytes)
    output.flush()
  }

  override fun close() {
    client?.close()
    server.close()
  }
}

/** Damaged messages through the real library: each ends the connection and not the app. */
class DamagedMessageTest {
  private fun heard(vararg frames: Any, until: (LinkEvent) -> Boolean): List<LinkEvent> {
    val events = LinkedBlockingQueue<LinkEvent>()
    val heard = mutableListOf<LinkEvent>()
    BadDesktop(frames.toList()).use { desktop ->
      val link = SocketLink(Computer("bad", "127.0.0.1", desktop.port), emptyMap()) { it() }
      link.onEvent = events::add
      link.open()
      do {
        heard.add(events.poll(60, TimeUnit.SECONDS) ?: error("heard only $heard"))
      } while (!until(heard.last()))
      link.close()
    }
    return heard
  }

  private fun assertEnds(vararg frames: Any) {
    heard(*frames) { it == LinkEvent.Closed }
  }

  @Test
  fun aBinaryMessageNobodyAnnounced() {
    assertEnds(OPEN, CONNECTED, byteArrayOf(1))
  }

  @Test
  fun aCountThatIsMissing() {
    assertEnds(OPEN, CONNECTED, """45-["get_clip"]""")
  }

  @Test
  fun aMessageWithoutContent() {
    assertEnds(OPEN, CONNECTED, "42")
    assertEnds(OPEN, CONNECTED, "451-", byteArrayOf(1))
  }

  @Test
  fun aFirstMessageThatOpensNothing() {
    assertEnds("0")
  }

  @Test
  fun aNameThatIsNoTextBeforeTheConnectionIsConfirmed() {
    assertEnds(OPEN, """42[7,{}]""")
  }

  @Test
  fun moreObjectsThanFitInMemory() {
    assertEnds(OPEN, CONNECTED, "42[\"a\",[" + "{},".repeat(9_500_000) + "{}]]")
  }

  /** Android's parser reads single quotes, so the `"` in them opens no text for it. */
  @Test
  fun bracketsBehindAQuoteInSingleQuotes() {
    assertEnds(OPEN, CONNECTED, "42[\"x\",'\"'," + "[".repeat(200_000))
  }

  @Test
  fun aMessageAndASoundThatAreWholeArrive() {
    val sound = """451-["get_audio_binary",{"clipId":"a","audio":{"_placeholder":true,"num":0}}]"""
    val heard =
        heard(OPEN, CONNECTED, GRANTED, sound, ByteArray(100_000_000)) {
          (it as? LinkEvent.Received)?.message is Message.SoundReply
        }
    assertEquals(LinkEvent.Received(Message.AuthGranted), heard.first())
    val reply = (heard.last() as LinkEvent.Received).message as Message.SoundReply
    assertTrue(reply.bytes?.size == 100_000_000)
  }
}
