/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.basslet.hapticsstudio.MainActivity
import io.github.basslet.hapticsstudio.playback.Device
import io.github.basslet.hapticsstudio.playback.SystemMotor
import io.github.basslet.hapticsstudio.playback.SystemSound
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.UUID
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The Mac that runs the emulator. */
private const val HOST = "10.0.2.2"
private val ALL = setOf("with-sound", "without-sound", "without-haptics", "trimmed", "short", "long")

private fun argument(name: String): Int? =
    InstrumentationRegistry.getArguments().getString(name)?.toInt()

/** Against `scripts/test_desktop.js`; `test_desktop.sh` starts it and runs these. */
class LiveDesktopTest {
  private val main = Handler(Looper.getMainLooper())
  private val phones = mutableListOf<Desktop>()
  private val hasEnvelopes = SystemMotor(Device.context).hasFrequency

  private val port: Int
    get() = argument("desktopPort").also { assumeTrue(it != null) }!!

  /** A phone of its own, with the app's socket, cache and clock. */
  private fun phone(): Desktop {
    val name = UUID.randomUUID().toString()
    val query = phoneQuery(Device.context, name)
    val post: (() -> Unit) -> Unit = { main.post(it) }
    return Device.onMain {
      Desktop(
              finder = UdpFinder(Device.context, post),
              cache = ClipCache(File(Device.context.cacheDir, name)),
              makeLink = { SocketLink(it, query, post) },
              wantsEnvelopes = hasEnvelopes,
          )
          .also(phones::add)
    }
  }

  @After
  fun leave() {
    Device.onMain { phones.forEach { it.disconnect() } }
  }

  private fun until(what: String, seconds: Long = 30, done: () -> Boolean) =
      Device.until(what, seconds * 1000, done)

  private val Desktop.clips
    get() = project.clips.value

  private val Desktop.openId
    get() = project.openId.value

  private fun Desktop.lengthMs(id: String) = clips[id]?.shape?.lengthMs

  private fun pair(desktop: Desktop, port: Int, code: String = "1234") {
    Device.onMain { assertEquals(null, desktop.connect("$HOST:$port")) }
    until("the code") { desktop.state.value is ConnectionState.CodeAsked }
    Device.onMain { desktop.sendCode(code) }
  }

  /** A command of the test desktop. */
  private fun command(path: String, port: Int, body: JSONObject = JSONObject()): JSONObject {
    val request = URL("http://$HOST:${port + 1}/$path").openConnection() as HttpURLConnection
    request.connectTimeout = 30_000
    request.readTimeout = 30_000
    if (path != "state") {
      request.requestMethod = "POST"
      request.doOutput = true
      request.outputStream.use { it.write(body.toString().toByteArray()) }
    }
    assertEquals(200, request.responseCode)
    return JSONObject(request.inputStream.bufferedReader().use { it.readText() })
  }

  @Test
  fun pairsAfterAWrongCodeAndReceivesEveryClip() {
    val port = port
    val desktop = phone()
    pair(desktop, port, code = "0000")
    until("the refusal") { desktop.state.value is ConnectionState.CodeWrong }
    Device.onMain { desktop.sendCode("1234") }
    until("all clips", 90) { desktop.clips.keys == ALL }
    assertTrue(desktop.state.value is ConnectionState.Connected)
    assertEquals("Test desktop", desktop.project.project.value?.name)
    // The typed address gives way to the name the desktop says.
    assertNotEquals(HOST, desktop.paired.value?.name)
    assertEquals(HOST, desktop.paired.value?.host)
    SystemSound(Device.context).use { speaker ->
      for (clip in desktop.clips.values) {
        if (clip.id == "without-haptics") continue
        assertNotNull(clip.id, clip.waveform)
        assertNotNull(clip.id, clip.withoutEmphasis)
        if (hasEnvelopes) assertNotNull(clip.id, clip.envelope)
        val readable =
            Device.onMain {
              val voice =
                  clip.sound?.let { speaker.prepare(it, clip.trimAt, clip.shape.lengthMs) }
              (voice?.awaitReady() == true).also { voice?.release() }
            }
        assertEquals(clip.id, clip.id != "without-sound", readable)
      }
    }
    assertEquals(0, desktop.lengthMs("without-haptics"))
    assertEquals(1.0, desktop.clips["trimmed"]?.trimAt)
    assertEquals(1000, desktop.lengthMs("trimmed"))
    assertEquals(50, desktop.lengthMs("short"))
    assertEquals(30_000, desktop.lengthMs("long"))
    // `test_desktop.sh` pads this sound to the size of a long clip's.
    assertTrue(File(desktop.clips["long"]!!.sound!!.path).length() > 100_000_000)
    // Known from now on: no code.
    Device.onMain { desktop.disconnect() }
    assertTrue(desktop.clips.isEmpty())
    Device.onMain { desktop.connect("$HOST:$port") }
    until("the clips again", 90) { desktop.clips.keys == ALL }
  }

  @Test
  fun twoPhonesFollowPickEditAndTrim() {
    val port = port
    val phones = listOf(phone(), phone())
    val (one, two) = phones
    for (desktop in phones) {
      pair(desktop, port)
      until("all clips", 90) { desktop.clips.keys == ALL }
    }
    command("select", port, JSONObject().put("clipId", "short"))
    until("both to follow") { one.openId == "short" && two.openId == "short" }

    Device.onMain {
      one.pick("long")
      one.pick("with-sound")
    }
    assertEquals("with-sound", one.openId)
    until("the other phone") { two.openId == "with-sound" }
    Thread.sleep(1000)
    assertEquals("with-sound", one.openId)
    assertEquals("with-sound", two.openId)
    assertEquals("with-sound", command("state", port).getString("currentClipId"))

    val before = one.clips.getValue("with-sound")
    command("edit", port, JSONObject().put("amplitude", 0.7))
    until("the edit on both") { phones.all { it.clips["with-sound"]?.shape != before.shape } }
    assertNotEquals(before.waveform, one.clips["with-sound"]?.waveform)
    assertEquals("with-sound", one.project.lastChange.value?.clipId)

    command("trim", port, JSONObject().put("trimAt", 0.5))
    until("the trim on both") { phones.all { it.lengthMs("with-sound") == 500 } }
    assertEquals(0.5, two.clips["with-sound"]?.trimAt)
    command("trim", port, JSONObject().put("trimAt", JSONObject.NULL))
    until("the trim gone") { two.lengthMs("with-sound") == 1000 }
  }

  @Test
  fun aServerThatStopsIsFoundAgain() {
    val port = port
    val desktop = phone()
    pair(desktop, port)
    until("all clips", 90) { desktop.clips.keys == ALL }
    command("stop", port)
    until("the loss") { desktop.state.value is ConnectionState.Lost }
    assertEquals(ALL, desktop.clips.keys)
    Thread.sleep(4000)
    command("start", port)
    until("the connection", 40) { desktop.state.value.isConnected }
    val before = desktop.clips.getValue("with-sound").shape
    command("edit", port, JSONObject().put("amplitude", 0.3))
    until("an edit over the new connection") { desktop.clips["with-sound"]?.shape != before }
  }

  @Test
  fun anOlderDesktopIsNamedAndItsClipsArrive() {
    val port = argument("olderPort").also { assumeTrue(it != null) }!!
    val desktop = phone()
    pair(desktop, port)
    // It never answers for the clip without haptics, which is given up after all tries.
    until("all clips", 120) { desktop.clips.keys == ALL }
    assertTrue(desktop.state.value is ConnectionState.Older)
    // It says no name.
    assertEquals(HOST, desktop.paired.value?.name)
    assertNotNull(desktop.clips["with-sound"]?.waveform)
    assertEquals(0, desktop.lengthMs("without-haptics"))
    Device.onMain { desktop.pick("short") }
    until("the pick") { command("state", port).getString("currentClipId") == "short" }
  }

  @Test
  fun aPortNobodyListensOnIsUnreachable() {
    port
    val desktop = phone()
    Device.onMain { desktop.connect("$HOST:19138") }
    until("the answer") { desktop.state.value is ConnectionState.Unreachable }
  }

  @Test
  fun theLaunchArgumentNamesThePortOfTheAppsOwnConnection() {
    val port = port
    val intent =
        Intent(Device.context, MainActivity::class.java).putExtra(Address.PORT_EXTRA, port)
    ActivityScenario.launch<MainActivity>(intent).use { scenario ->
      lateinit var desktop: Desktop
      scenario.onActivity {
        desktop = ViewModelProvider(it)[DesktopModel::class.java].desktop
        desktop.connect(HOST)
      }
      // Paired before or not, the app's own phone is answered.
      until("an answer") {
        desktop.state.value is ConnectionState.CodeAsked || desktop.state.value.isConnected
      }
      assertEquals(port, (desktop.state.value as ConnectionState.About).computer.port)
    }
  }

  /** Over the phone's own loopback: an emulator hears no broadcast of the Mac. */
  @Test
  fun hearsAnAnnouncement() {
    var found: Computer? = null
    val finder = Device.onMain {
      UdpFinder(Device.context, { main.post(it) }, listenPort = 19139).also {
        it.onFound = { computer -> found = computer }
        it.start()
      }
    }
    val data = """{"hostname":"studio","port":19130}""".toByteArray()
    DatagramSocket().use { sender ->
      until("the announcement") {
        sender.send(DatagramPacket(data, data.size, InetAddress.getByName("127.0.0.1"), 19139))
        found != null
      }
    }
    Device.onMain { finder.stop() }
    assertEquals(Computer("studio", "127.0.0.1", 19130), found)
  }
}
