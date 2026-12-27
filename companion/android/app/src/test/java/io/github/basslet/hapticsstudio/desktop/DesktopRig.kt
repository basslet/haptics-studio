/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.playback.RenderedClip
import java.io.File
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject

val STUDIO = Computer("studio", "studio", 9999)

/** A recorded connection. */
class FakeLink : Link {
  override var onEvent: ((LinkEvent) -> Unit)? = null
  private val sent = mutableListOf<Pair<String, JSONObject?>>()
  var isOpen = false
    private set

  override fun open() {
    isOpen = true
  }

  override fun close() {
    isOpen = false
  }

  override fun send(event: String, fields: JSONObject?) {
    sent.add(event to fields)
  }

  /** What was sent since the last time, as "get_android kick plain". */
  fun take(): List<String> =
      sent
          .map { (event, fields) ->
            listOfNotNull(
                    event,
                    fields?.opt("clipId") as? String,
                    "plain".takeIf { fields?.opt("emphasis") == false },
                    fields?.opt("authCode") as? String,
                )
                .joinToString(" ")
          }
          .also { sent.clear() }
}

/**
 * [Desktop] with a recorded socket, a finder and a clock the test moves. The replies are those the
 * test desktop sent, from `desktop-replies.json`.
 */
class DesktopRig(
    cacheLimit: Long = Limits.CACHED_SOUNDS,
    kept: MutableMap<String, Any> = mutableMapOf(),
    envelopes: Boolean = false,
) : Finder {
  override var onFound: ((Computer) -> Unit)? = null
  var isLooking = false
    private set

  val links = mutableListOf<FakeLink>()
  val changed = mutableListOf<RenderedClip>()
  var isRefused = false
  private val temporary = Files.createTempDirectory("desktop").toFile()
  val folder = File(temporary, "project")
  private var now = 0L
  private val timers = mutableListOf<Pair<Long, () -> Unit>>()

  val desktop =
      Desktop(
              finder = this,
              cache = ClipCache(folder, cacheLimit, ::isRiff),
              makeLink = { FakeLink().also(links::add) },
              isRefused = { isRefused },
              wait = { ms, then -> timers.add(now + ms to then) },
              now = { now },
              memory =
                  PairedComputer({ kept[it] }) { values ->
                    for ((name, value) in values) {
                      if (value == null) kept.remove(name) else kept[name] = value
                    }
                  },
              wantsEnvelopes = envelopes,
          )
          .also { it.project.onClip = changed::add }

  val link: FakeLink
    get() = links.last()

  val clips: Map<String, RenderedClip>
    get() = desktop.project.clips.value

  val state: ConnectionState
    get() = desktop.state.value

  val cachedFiles: List<String>
    get() = folder.list()?.sorted() ?: emptyList()

  override fun start() {
    isLooking = true
  }

  override fun stop() {
    isLooking = false
  }

  fun after(ms: Int, then: () -> Unit) {
    timers.add(now + ms to then)
  }

  fun advance(ms: Int) {
    val end = now + ms
    while (true) {
      val next = timers.filter { it.first <= end }.minByOrNull { it.first } ?: break
      timers.remove(next)
      now = next.first
      next.second()
    }
    now = end
  }

  /** A message as the socket hands it on: read, and dropped when it means nothing. */
  fun emit(event: String, payload: Any? = null) {
    Message.read(event, payload)?.let { link.onEvent?.invoke(LinkEvent.Received(it)) }
  }

  fun close() {
    link.onEvent?.invoke(LinkEvent.Closed)
  }

  /** Connected, with the project of [ids] received. */
  fun connect(vararg ids: String, current: String? = null, older: Boolean = false) {
    desktop.connect(STUDIO)
    emit("auth_granted")
    emit("current_project", project(ids.toList(), current, older = older))
  }

  /** `clip_update` of a clip that has [sound]. */
  fun update(id: String, clip: String = "clip", sound: ByteArray? = sound()) {
    emit("clip_update", reply(clip, "clipId" to id, "audio" to file(sound)))
  }

  /** The haptics and both renderings. */
  fun answerHaptics(id: String, clip: String = "clip", sound: ByteArray? = sound()) {
    emit("get_clip", reply(clip, "clipId" to id, "audio" to file(sound)))
    emit("get_android", reply("android", "clipId" to id))
    emit("get_android", reply("androidPlain", "clipId" to id))
  }

  fun answerSound(id: String, bytes: ByteArray? = sound()) {
    emit("get_audio_binary", audio(id, bytes))
  }

  /** Everything of these clips, the sounds after all haptics as the app asks for them. */
  fun answer(vararg ids: String, clip: String = "clip", sound: ByteArray? = sound()) {
    ids.forEach { answerHaptics(it, clip, sound) }
    if (sound != null) ids.forEach { answerSound(it, sound) }
  }

  companion object {
    private val replies: JSONObject by lazy {
      JSONObject(
          DesktopRig::class
              .java
              .getResourceAsStream("/desktop-replies.json")!!
              .bufferedReader()
              .readText())
    }

    /** A captured reply, with some fields changed. */
    fun reply(name: String, vararg changes: Pair<String, Any?>): JSONObject =
        JSONObject(replies.getJSONObject(name).toString()).also { copy ->
          changes.forEach { (key, value) -> copy.put(key, value ?: JSONObject.NULL) }
        }

    fun audio(id: String, bytes: ByteArray?): JSONObject =
        JSONObject().put("clipId", id).put("audio", bytes ?: JSONObject.NULL)

    fun sound(mark: Int = 1): ByteArray = "RIFF".toByteArray() + mark.toByte()

    /** Stands in for the phone's reader, which the unit tests do not have. */
    fun isRiff(file: File) = file.readBytes().decodeToString().startsWith("RIFF")

    /** The `audio` of a clip reply: the desktop names a version of the file, or none is there. */
    fun file(sound: ByteArray?): JSONObject {
      val audio = JSONObject().put("name", "Sound").put("exists", sound != null)
      if (sound != null) audio.put("version", "${sound.size}-${sound.contentHashCode()}")
      return audio
    }

    /** `current_project` with these clips, in one folder. */
    fun project(
        ids: List<String>,
        current: String? = null,
        lastUpdate: Map<String, Long> = emptyMap(),
        id: String = "test-desktop",
        older: Boolean = false,
    ): JSONObject =
        reply(
            if (older) "olderProject" else "project",
            "id" to id,
            "clips" to
                JSONArray(
                    ids.map {
                      JSONObject()
                          .put("clipId", it)
                          .put("name", "Name $it")
                          .put("lastUpdate", lastUpdate[it] ?: 1)
                    }),
            "groups" to
                JSONArray()
                    .put(
                        JSONObject()
                            .put("id", "g")
                            .put("name", "Cases")
                            .put("isFolder", true)
                            .put("clips", JSONArray(ids))),
            "currentClipId" to (current ?: ids.firstOrNull() ?: ""),
        )
  }
}
