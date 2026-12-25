/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.model.AndroidWaveform
import org.json.JSONObject

/** A clip with everything on the phone; no [data] for a clip without haptics. */
class Fetched(
    val id: String,
    val data: ClipData?,
    val waveform: AndroidWaveform?,
    val plain: AndroidWaveform?,
    val sound: ByteArray?,
    /** Whether the desktop announced a change. */
    val isUpdate: Boolean,
)

/**
 * Gets the pieces of each clip: its haptics, both renderings and its sound. It asks for each once,
 * and again when no reply comes. [order] is the ids by interest, the open clip first.
 */
class Fetcher(
    private val wait: (ms: Int, then: () -> Unit) -> Unit,
    private val send: (event: String, fields: JSONObject) -> Unit,
    private val order: () -> List<String>,
    private val onFetched: (Fetched) -> Unit,
) {
  private enum class Piece {
    CLIP,
    WAVEFORM,
    PLAIN,
    SOUND,
  }

  private class Job(var lastUpdate: Long) {
    var isUpdate = false
    var hasData = false
    var data: ClipData? = null
    var waveform: AndroidWaveform? = null
    var plain: AndroidWaveform? = null
    var hasSound = false
    var sound: ByteArray? = null

    /** Asked for and not answered. */
    val asked = mutableSetOf<Piece>()
    var tries = 0
    var timer = 0

    /** What is here is out of date; what is asked for was not rendered yet and will not be. */
    fun discard() {
      hasData = false
      data = null
      waveform = null
      plain = null
      hasSound = false
      sound = null
      tries = 0
    }
  }

  /** The older desktop knows no rendering without emphasis. */
  var isOlder = false

  private val queued = mutableMapOf<String, Job>()
  private val active = mutableMapOf<String, Job>()

  /** `lastUpdate` of what is here, or was given up. */
  private val held = mutableMapOf<String, Long>()
  private val failed = mutableSetOf<String>()
  private var timers = 0

  /** Fetches the clip unless the phone holds it as of [lastUpdate]. */
  fun want(id: String, lastUpdate: Long) {
    val job = active[id]
    if (job != null) {
      if (job.lastUpdate == lastUpdate) return
      job.discard()
      job.lastUpdate = lastUpdate
      ask(id)
    } else if (held[id] != lastUpdate) {
      queued[id] = Job(lastUpdate)
    }
  }

  /** The desktop announced a change. */
  fun updated(id: String, data: ClipData?) {
    val job = active.getOrPut(id) { queued.remove(id) ?: Job(0) }
    job.discard()
    job.isUpdate = true
    job.lastUpdate = data?.lastUpdate ?: job.lastUpdate
    job.hasData = true
    job.data = data
    ask(id)
    finish(id)
  }

  fun fill() {
    order().forEachIndexed { index, id ->
      // The open clip does not wait for a free place.
      if (id in queued && (active.size < Timing.CLIPS_AT_ONCE || index == 0)) {
        active[id] = queued.remove(id)!!
        ask(id)
      }
    }
  }

  fun receiveClip(id: String, data: ClipData?) =
      arrived(id, Piece.CLIP) {
        it.hasData = true
        it.data = data
      }

  fun receiveRendering(id: String, waveform: AndroidWaveform?, plain: Boolean) {
    // A rendering that failed counts as one that never came.
    if (waveform == null) return
    arrived(id, if (plain) Piece.PLAIN else Piece.WAVEFORM) {
      if (plain) it.plain = waveform else it.waveform = waveform
    }
  }

  fun receiveSound(id: String, bytes: ByteArray?) =
      arrived(id, Piece.SOUND) {
        it.hasSound = true
        it.sound = bytes
      }

  /** Drops the clips the project no longer has. */
  fun keep(ids: Set<String>) {
    queued.keys.retainAll(ids)
    active.keys.retainAll(ids)
    held.keys.retainAll(ids)
  }

  /** The connection is gone: nothing asked for will come. */
  fun reset() {
    queued.clear()
    active.clear()
    failed.forEach { held.remove(it) }
    failed.clear()
  }

  fun forget() {
    reset()
    held.clear()
  }

  private fun arrived(id: String, piece: Piece, store: (Job) -> Unit) {
    val job = active[id] ?: return
    store(job)
    job.asked.remove(piece)
    arm(id, job)
    finish(id)
  }

  private fun ask(id: String) {
    val job = active[id] ?: return
    val missing = mutableListOf<Piece>()
    // A clip that is known to have no haptics needs nothing more.
    if (!job.hasData || (job.data?.shape?.lengthMs ?: 0) > 0) {
      if (!job.hasData) missing.add(Piece.CLIP)
      if (job.waveform == null) missing.add(Piece.WAVEFORM)
      if (job.plain == null && !isOlder) missing.add(Piece.PLAIN)
      if (!job.hasSound) missing.add(Piece.SOUND)
    }
    for (piece in missing) {
      if (!job.asked.add(piece)) continue
      val fields = JSONObject().put("clipId", id)
      when (piece) {
        Piece.CLIP -> send("get_clip", fields)
        Piece.WAVEFORM -> send("get_android", fields)
        Piece.PLAIN -> send("get_android", fields.put("emphasis", false))
        Piece.SOUND -> send("get_audio", fields.put("binary", true))
      }
    }
    arm(id, job)
  }

  private fun arm(id: String, job: Job) {
    val timer = ++timers
    job.timer = timer
    val soundComing = active.values.any { Piece.SOUND in it.asked }
    wait(if (soundComing) Timing.SOUND_MS else Timing.REPLY_MS) { late(id, timer) }
  }

  private fun late(id: String, timer: Int) {
    val job = active[id]?.takeIf { it.timer == timer } ?: return
    job.tries++
    job.asked.clear()
    if (job.tries < Timing.TRIES) {
      ask(id)
      return
    }
    active.remove(id)
    held[id] = job.lastUpdate
    // The older desktop never answers for a clip without haptics.
    if (isOlder && !job.hasData && job.waveform == null) deliver(id, job) else failed.add(id)
    fill()
  }

  /** Delivers the clip once all of it is here. */
  private fun finish(id: String) {
    val job = active[id]?.takeIf { it.hasData } ?: return
    val lengthMs = job.data?.shape?.lengthMs ?: 0
    if (lengthMs > 0) {
      if (isOlder) job.plain = job.waveform
      // The player stops counting at the clip's length: a longer rendering could not be stopped.
      if ((job.waveform?.timings?.sum() ?: 0) > lengthMs) job.waveform = null
      if ((job.plain?.timings?.sum() ?: 0) > lengthMs) job.plain = null
      if (job.waveform == null || job.plain == null || !job.hasSound) return
    }
    active.remove(id)
    held[id] = job.lastUpdate
    deliver(id, job)
    fill()
  }

  private fun deliver(id: String, job: Job) {
    val data = job.data?.takeIf { it.shape.lengthMs > 0 }
    onFetched(
        if (data == null) Fetched(id, null, null, null, null, job.isUpdate)
        else Fetched(id, data, job.waveform, job.plain, job.sound, job.isUpdate))
  }
}
