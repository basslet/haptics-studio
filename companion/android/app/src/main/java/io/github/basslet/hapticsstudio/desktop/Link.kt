/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.socket.client.IO
import io.socket.client.Socket
import io.socket.thread.EventThread
import java.net.URI
import java.net.URISyntaxException
import java.net.URLEncoder
import java.util.concurrent.Executors
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject

sealed interface LinkEvent {
  data class Received(val message: Message) : LinkEvent

  /** The connection could not be made or is gone. */
  data object Closed : LinkEvent
}

/** One connection to the desktop. It does not try again by itself. */
interface Link {
  var onEvent: ((LinkEvent) -> Unit)?

  fun open()

  fun close()

  fun send(event: String, fields: JSONObject? = null)
}

/** [Link] over Socket.IO; [post] brings what it hears to the main thread. */
class SocketLink(
    private val computer: Computer,
    private val query: Map<String, String>,
    private val post: (() -> Unit) -> Unit,
) : Link {
  override var onEvent: ((LinkEvent) -> Unit)? = null
  private var socket: Socket? = null

  private fun tell(event: LinkEvent) = post { onEvent?.invoke(event) }

  override fun open() {
    val options =
        IO.Options().also {
          it.path = "/ws"
          it.transports = arrayOf("websocket")
          it.reconnection = false
          it.forceNew = true
          it.query =
              query.entries.joinToString("&") { (key, value) ->
                "$key=${URLEncoder.encode(value, "UTF-8")}"
              }
          it.webSocketFactory = GuardedSockets(survivingClient { tell(LinkEvent.Closed) })
        }
    val next =
        try {
          IO.socket(URI("http", null, computer.host, computer.port, null, null, null), options)
        } catch (e: URISyntaxException) {
          return tell(LinkEvent.Closed)
        } catch (e: RuntimeException) {
          // The library reports a host it cannot use with various unchecked exceptions.
          return tell(LinkEvent.Closed)
        }
    next.onAnyIncoming { args ->
      val name = args.firstOrNull() as? String ?: return@onAnyIncoming
      // Read here, off the main thread.
      Message.read(name, args.getOrNull(1))?.let { tell(LinkEvent.Received(it)) }
    }
    next.on(Socket.EVENT_CONNECT_ERROR) { tell(LinkEvent.Closed) }
    next.on(Socket.EVENT_DISCONNECT) { tell(LinkEvent.Closed) }
    socket = next
    next.connect()
  }

  override fun close() {
    socket?.off()
    socket?.offAnyIncoming()
    socket?.disconnect()
    socket = null
  }

  override fun send(event: String, fields: JSONObject?) {
    if (fields == null) socket?.emit(event) else socket?.emit(event, fields)
  }
}

/** Whether a message is too long or too deep for the parser, which calls itself for every level. */
internal fun tooMuch(text: String): Boolean {
  if (text.length > Limits.MESSAGE) return true
  var depth = 0
  var quoted = false
  var i = 0
  while (i < text.length) {
    val c = text[i]
    if (quoted) {
      if (c == '\\') i++ else if (c == '"') quoted = false
    } else if (c == '"') {
      quoted = true
    } else if (c == '[' || c == '{') {
      if (++depth > Limits.DEPTH) return true
    } else if (c == ']' || c == '}') {
      depth--
    }
    i++
  }
  return false
}

/**
 * A message is held whole in memory, more than once. Running out of it while one arrives ends the
 * connection and not the app.
 */
private fun survivingClient(onTooLarge: () -> Unit): OkHttpClient {
  val threads = Executors.newCachedThreadPool { task ->
    Thread(task).apply {
      uncaughtExceptionHandler =
          Thread.UncaughtExceptionHandler { thread, e ->
            if (e is OutOfMemoryError) onTooLarge()
            else Thread.getDefaultUncaughtExceptionHandler()?.uncaughtException(thread, e)
          }
    }
  }
  return OkHttpClient.Builder().dispatcher(Dispatcher(threads)).build()
}

/** Looks at what arrives before the library parses it, and ends a connection that sends too much. */
private class GuardedSockets(private val client: OkHttpClient) : WebSocket.Factory {
  override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket =
      client.newWebSocket(request, Guard(listener))
}

/**
 * The library parses on a thread of its own and catches little. Its `exec` runs at once on that
 * thread, so what it throws while it parses is caught here and ends the connection.
 */
internal class Guard(
    private val next: WebSocketListener,
    private val soundLimit: Int = Limits.SOUND,
) : WebSocketListener() {
  private fun parse(webSocket: WebSocket, message: () -> Unit) =
      EventThread.exec {
        try {
          message()
        } catch (e: RuntimeException) {
          webSocket.cancel()
        } catch (e: OutOfMemoryError) {
          webSocket.cancel()
        } catch (e: StackOverflowError) {
          webSocket.cancel()
        }
      }

  override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) =
      next.onOpen(webSocket, response)

  override fun onMessage(webSocket: WebSocket, text: String) {
    if (tooMuch(text)) webSocket.cancel()
    else parse(webSocket) { next.onMessage(webSocket, text) }
  }

  override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
    if (bytes.size() > soundLimit) webSocket.cancel()
    else parse(webSocket) { next.onMessage(webSocket, bytes) }
  }

  override fun onClosing(webSocket: WebSocket, code: Int, reason: String) =
      next.onClosing(webSocket, code, reason)

  override fun onClosed(webSocket: WebSocket, code: Int, reason: String) =
      next.onClosed(webSocket, code, reason)

  override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) =
      next.onFailure(webSocket, t, response)
}
