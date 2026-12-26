/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import android.content.res.AssetManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * A desktop made up for debug builds, so that a test of the screens reaches every state without a
 * network. It speaks the desktop's messages, with the demos as the clips of its project. [state]
 * is `new` (a computer is found), `nothing`, `refused`, `unreachable`, or what a paired phone
 * meets: `paired`, `lost`, `older`, `empty` (the open clip has no haptics), `noclips`.
 */
internal class DebugDesktop(
    val state: String,
    private val assets: AssetManager,
    private val post: (ms: Int, () -> Unit) -> Unit,
) : Finder {
  val computer = Computer("MacBook Pro", "192.168.1.20", Address.DESKTOP_PORT)
  val isPaired = state in listOf("paired", "lost", "older", "empty", "noclips")
  val isRefused = state == "refused"
  override var onFound: ((Computer) -> Unit)? = null

  /** As a desktop, it asks a phone for the code once. */
  private var isKnown = false

  /** A lost computer stays lost. */
  private var isGone = false
  private var requests = 0

  override fun start() {
    if (state != "nothing") onFound?.invoke(computer)
  }

  override fun stop() = Unit

  fun link(): Link = Recorded()

  /** Folder, then the clips in it with the demo each sounds like; `null` has no haptics. */
  private val groups =
      if (state == "noclips") emptyList()
      else
          listOf(
              null to listOf("can_drop" to "kick"),
              "Doors" to listOf("drawer_open" to "mallet", "box_open" to "gear", "gate_open" to null),
              "Machines" to listOf("engine_run" to "rain", "servo" to "rowing"),
              "Controls" to listOf("toggle" to "switch"),
          )

  private val demoOf = groups.flatMap { it.second }.toMap().toMutableMap()

  /** The lengths the demos do not have. */
  private val lengths = mapOf("engine_run" to 30_000, "toggle" to 50)

  private fun project() =
      JSONObject()
          .put("id", "debug")
          .put("name", "Objects")
          .put("currentClipId", if (state == "empty") "gate_open" else "drawer_open")
          .put("protocol", if (state == "older") 1 else 2)
          .put(
              "clips",
              JSONArray(
                  demoOf.keys.map {
                    JSONObject().put("clipId", it).put("name", it).put("lastUpdate", 1)
                  }))
          .put(
              "groups",
              JSONArray(
                  groups.map { (folder, clips) ->
                    JSONObject()
                        .put("name", folder ?: "")
                        .put("isFolder", folder != null)
                        .put("clips", JSONArray(clips.map { it.first }))
                  }))

  private fun file(id: String) =
      demoOf[id]?.let { demo ->
        JSONObject(assets.open("clips/$demo.json").bufferedReader().use { it.readText() })
      }

  /** How much longer or shorter than its demo a clip is. */
  private fun factor(id: String): Double {
    val ms = lengths[id] ?: return 1.0
    val amplitude = envelopes(file(id) ?: return 1.0).getJSONArray("amplitude")
    return ms / 1000.0 / amplitude.getJSONObject(amplitude.length() - 1).getDouble("time")
  }

  private fun envelopes(file: JSONObject) =
      file.getJSONObject("haptic").getJSONObject("signals").getJSONObject("continuous").getJSONObject("envelopes")

  private fun haptic(id: String): Any {
    val file = file(id) ?: return JSONObject.NULL
    val factor = factor(id)
    for (name in listOf("amplitude", "frequency")) {
      val points = envelopes(file).optJSONArray(name) ?: continue
      for (i in 0 until points.length()) {
        val point = points.getJSONObject(i)
        point.put("time", point.getDouble("time") * factor)
      }
    }
    return file.getJSONObject("haptic").toString()
  }

  /** The waveform of a clip, no longer than its haptics. */
  private fun waveform(id: String, plain: Boolean): Any {
    val file = file(id) ?: return JSONObject.NULL
    val waveform =
        (if (plain) file.getJSONObject("withoutEmphasis") else file).getJSONObject("waveform")
    val timings = waveform.getJSONArray("timings")
    val factor = factor(id)
    var before = 0L
    var scaled = 0L
    for (i in 0 until timings.length()) {
      before += timings.getLong(i)
      val end = (before * factor).toLong()
      timings.put(i, end - scaled)
      scaled = end
    }
    return waveform
  }

  private fun clip(id: String) =
      JSONObject()
          .put("clipId", id)
          .put("haptic", haptic(id))
          .put("audio", JSONObject().put("exists", id in demoOf && demoOf[id] != null))
          .put("lastUpdate", 1)

  private inner class Recorded : Link {
    override var onEvent: ((LinkEvent) -> Unit)? = null
    private var isEdited = false

    private fun tell(event: String, payload: Any? = null) =
        post(0) { Message.read(event, payload)?.let { onEvent?.invoke(LinkEvent.Received(it)) } }

    private fun drop(ms: Int) = post(ms) { onEvent?.invoke(LinkEvent.Closed) }

    override fun open() {
      when {
        state == "refused" || state == "unreachable" || isGone -> drop(0)
        isKnown || isPaired -> tell("auth_granted")
        else -> tell("auth_required")
      }
    }

    override fun close() {
      onEvent = null
    }

    /** Gone once the phone has asked for nothing for a while: then it holds all clips. */
    private fun dropWhenLoaded() {
      val last = ++requests
      post(QUIET_MS) {
        if (last != requests) return@post
        isGone = true
        onEvent?.invoke(LinkEvent.Closed)
      }
    }

    override fun send(event: String, fields: JSONObject?) {
      if (state == "lost") dropWhenLoaded()
      val id = fields?.optString("clipId").orEmpty()
      when (event) {
        "auth_request" ->
            if (fields?.optString("authCode") == CODE) {
              isKnown = true
              tell("auth_granted")
            } else {
              tell("auth_request", JSONObject().put("status", "error"))
            }
        "current_project" -> tell("current_project", project())
        "get_clip" -> tell("get_clip", clip(id))
        "get_android" -> tell("get_android", rendering(id, fields?.opt("emphasis") == false))
        "get_audio" -> sound(id)
      }
    }

    private fun rendering(id: String, plain: Boolean): JSONObject {
      val reply = JSONObject().put("clipId", id).put("data", waveform(id, plain))
      return if (plain) reply.put("emphasis", false) else reply
    }

    /** After its sound, one clip is edited, so that there is a last change to show. */
    private fun sound(id: String) {
      val bytes = demoOf[id]?.let { demo -> assets.open("clips/$demo.wav").use { it.readBytes() } }
      tell("get_audio_binary", JSONObject().put("clipId", id).put("audio", bytes ?: JSONObject.NULL))
      if (id != "drawer_open" || isEdited) return
      isEdited = true
      demoOf[id] = "rowing"
      tell("clip_update", clip(id))
    }
  }

  private companion object {
    const val CODE = "4827"
    const val QUIET_MS = 2000
  }
}
