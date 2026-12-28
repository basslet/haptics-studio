/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import kotlin.concurrent.thread
import org.json.JSONException
import org.json.JSONObject

/** Looks for desktops on the network. */
interface Finder {
  var onFound: ((Computer) -> Unit)?

  fun start()

  fun stop()
}

/** What the desktop sends: `{"hostname": …, "port": …}`, from the address [host]. */
internal fun announced(data: String, host: String): Computer? {
  if (data.length > Limits.TEXT) return null
  val json =
      try {
        JSONObject(data)
      } catch (e: JSONException) {
        return null
      }
  val name = (json.opt("hostname") as? String)?.takeIf { it.isNotEmpty() } ?: return null
  val port = (json.opt("port") as? Int)?.takeIf(Address::isPort) ?: return null
  return Computer(name, host, port)
}

/** Hears the desktop's UDP broadcast; [post] brings what it hears to the main thread. */
class UdpFinder(
    context: Context,
    private val post: (() -> Unit) -> Unit,
    private val listenPort: Int = 9998,
) : Finder {
  override var onFound: ((Computer) -> Unit)? = null

  /** Without it, the phone's Wi-Fi may drop broadcasts; held only while looking. */
  private val lock =
      context.applicationContext
          .getSystemService(WifiManager::class.java)
          .createMulticastLock("HapticsStudioDiscovery")
          .apply { setReferenceCounted(false) }
  private var socket: DatagramSocket? = null

  override fun start() {
    stop()
    val next =
        try {
          DatagramSocket(null).apply {
            reuseAddress = true
            bind(InetSocketAddress(listenPort))
          }
        } catch (e: IOException) {
          Log.w("Finder", "Cannot look for computers: ${e.javaClass.simpleName}")
          return
        }
    socket = next
    lock.acquire()
    thread(isDaemon = true) { listen(next) }
  }

  override fun stop() {
    socket?.close()
    socket = null
    if (lock.isHeld) lock.release()
  }

  private fun listen(from: DatagramSocket) {
    // One byte more than is taken, so that a longer one is told apart.
    val buffer = ByteArray(Limits.TEXT + 1)
    while (!from.isClosed) {
      val packet = DatagramPacket(buffer, buffer.size)
      try {
        from.receive(packet)
      } catch (e: IOException) {
        return
      }
      val host = packet.address?.hostAddress ?: continue
      val computer = announced(String(buffer, 0, packet.length), host) ?: continue
      post { if (socket === from) onFound?.invoke(computer) }
    }
  }
}
