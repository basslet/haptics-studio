/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.model.AndroidWaveform
import org.json.JSONObject

/** What became of a clip's sound. */
sealed interface Audio {
  /** The clip has none. */
  data object Silent : Audio

  /** The one the phone holds is still the one in the file. */
  data object Held : Audio

  class New(val bytes: ByteArray) : Audio

  /** The clip has one, and it did not come. */
  data object Missing : Audio
}

/** A clip with everything on the phone; no [data] for a clip without haptics. */
class Fetched(
    val id: String,
    val data: ClipData?,
    val waveform: AndroidWaveform?,
    val plain: AndroidWaveform?,
    val audio: Audio,
    /** Whether the desktop announced a change. */
    val isUpdate: Boolean,
)

/**
 * Gets the pieces of each clip: its haptics and both renderings, a few clips at a time, then its
 * sound, one sound at a time so that nothing waits long behind one. The open clip's sound comes
 * first, the others after the haptics of all. It asks for each once, and again when no reply comes.
 *
 * [order] is the ids by interest, the open clip first. [onFetched] returns whether the clip could be
 * kept as it is.
 */
class Fetcher(
    private val wait: (ms: Int, then: () -> Unit) -> Unit,
    private val wantsEnvelopes: Boolean,
    private val send: (event: String, fields: JSONObject) -> Unit,
    private val order: () -> List<String>,
    private val onFetched: (Fetched) -> Boolean,
    private val onFailed: (Set<String>) -> Unit,
) {
  private enum class Piece {
    CLIP,
    WAVEFORM,
    PLAIN,
    /** Asked for after what a clip is played with: none waits for it. */
    ENVELOPE,
  }

  private class Job(var lastUpdate: Long) {
    var isUpdate = false
    var hasData = false
    var data: ClipData? = null
    var waveform: AndroidWaveform? = null
    var plain: AndroidWaveform? = null
    var audio: Audio? = null

    /** Asked for and not answered. */
    val asked = mutableSetOf<Piece>()
    var tries = 0
    var timer = 0
  }

  /** A clip's sound, in the version the clip had when it was asked for. */
  private data class Sound(val id: String, val version: String?)

  /** The older desktop knows no rendering without emphasis and leaves requests unanswered. */
  var isOlder = false

  /** Waiting for a place, for their small pieces, and for their sound. */
  private val queued = mutableMapOf<String, Job>()
  private val active = mutableMapOf<String, Job>()
  private val waiting = mutableMapOf<String, Job>()
  private var sounding: Sound? = null
  private var soundTimer = 0

  /** How often the connection ended while a sound was on its way: it may be too long for it. */
  private val dropped = mutableMapOf<Sound, Int>()

  /** `lastUpdate` of what is here, or was given up. */
  private val held = mutableMapOf<String, Long>()

  /** The version of each sound on the phone. */
  private val versions = mutableMapOf<String, String>()

  /** Clips of which something could not be loaded. */
  private var failed = emptySet<String>()
    set(value) {
      if (value == field) return
      field = value
      onFailed(value)
    }

  private var timers = 0

  /** Fetches the clip unless the phone holds it as of [lastUpdate]; `true` when it starts over. */
  fun want(id: String, lastUpdate: Long): Boolean {
    val job = active[id] ?: waiting[id] ?: queued[id]
    if ((job?.lastUpdate ?: held[id]) == lastUpdate) return false
    if (job != null) change(id) { it.lastUpdate = lastUpdate }
    else queued[id] = Job(lastUpdate)
    return true
  }

  /** The desktop announced a change: what is here of the clip is out of date. */
  fun updated(id: String, data: ClipData?) {
    change(id) {
      it.isUpdate = true
      it.lastUpdate = data?.lastUpdate ?: it.lastUpdate
      it.hasData = true
      it.data = data
    }
    fill()
  }

  fun fill() {
    val ids = order()
    for ((index, id) in ids.withIndex()) {
      // The open clip does not wait for a free place: there is one more for it.
      val places = Timing.CLIPS_AT_ONCE + if (index == 0) 1 else 0
      if (id !in queued || active.size >= places) continue
      active[id] = queued.remove(id)!!
      ask(id)
      // What came with an announcement may be all there is to get.
      finish(id)
    }
    askSound(ids)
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

  /** The envelope is kept by the caller: a clip is complete without it. */
  fun receiveEnvelope(id: String) = arrived(id, Piece.ENVELOPE) {}

  /** Whether a new version of the clip is on its way. */
  fun isFetching(id: String) = id in queued || id in active || id in waiting

  fun receiveSound(id: String, bytes: ByteArray?) {
    val asked = sounding?.takeIf { it.id == id } ?: return
    sounding = null
    dropped.remove(asked)
    // What was behind it on the line is only now on its way.
    active.keys.forEach(::arm)
    // A sound that changed while it was on its way is asked for again.
    // shortcut: an older desktop names no version, so there the old sound can be taken for the
    // new one, if it is read while the change is announced.
    val job = waiting[id] ?: active[id]
    if (job != null && job.hasData && job.data?.soundVersion == asked.version) {
      job.audio =
          bytes?.let(Audio::New) ?: if (asked.version == null) Audio.Silent else Audio.Missing
      finish(id)
    }
    fill()
  }

  /** Drops the clips the project no longer has. */
  fun keep(ids: Set<String>) {
    for (map in listOf(queued, active, waiting, held, versions)) map.keys.retainAll(ids)
    failed = failed.intersect(ids)
  }

  /** The connection is gone: nothing asked for will come. What failed is tried again. */
  fun reset() {
    queued.clear()
    active.clear()
    waiting.clear()
    sounding?.let { dropped[it] = (dropped[it] ?: 0) + 1 }
    sounding = null
    failed.forEach(held::remove)
  }

  fun forget() {
    reset()
    held.clear()
    versions.clear()
    dropped.clear()
    failed = emptySet()
  }

  /** Starts a clip over: what had come of it shows the state before. */
  private fun change(id: String, apply: (Job) -> Unit) {
    val job = active[id] ?: waiting.remove(id) ?: queued[id] ?: Job(0)
    job.hasData = false
    job.data = null
    job.waveform = null
    job.plain = null
    job.audio = null
    job.tries = 0
    apply(job)
    if (id !in active) {
      job.asked.remove(Piece.ENVELOPE)
      queued[id] = job
      return
    }
    // What is still asked for was not rendered yet, so it will show the change.
    ask(id)
    finish(id)
  }

  private fun arrived(id: String, piece: Piece, store: (Job) -> Unit) {
    val job = active[id] ?: return
    // A reply nobody waits for must not postpone the others.
    if (!job.asked.remove(piece)) return
    store(job)
    arm(id)
    finish(id)
    fill()
  }

  private fun ask(id: String) {
    val job = active[id] ?: return
    val missing = mutableListOf<Piece>()
    // A clip that is known to have no haptics needs nothing more.
    if (!job.hasData || (job.data?.shape?.lengthMs ?: 0) > 0) {
      if (!job.hasData) missing.add(Piece.CLIP)
      if (job.waveform == null) missing.add(Piece.WAVEFORM)
      if (job.plain == null && !isOlder) missing.add(Piece.PLAIN)
      if (wantsEnvelopes && !isOlder) missing.add(Piece.ENVELOPE)
    }
    for (piece in missing) {
      if (!job.asked.add(piece)) continue
      val fields = JSONObject().put("clipId", id)
      when (piece) {
        Piece.CLIP -> send("get_clip", fields)
        Piece.ENVELOPE -> send("get_android_pwle", fields)
        Piece.WAVEFORM -> send("get_android", fields)
        Piece.PLAIN -> send("get_android", fields.put("emphasis", false))
      }
    }
    arm(id)
  }

  /**
   * One at a time. A clip that had to be asked again is not waited for, and a sound that was on its
   * way when the connection ended goes behind the others.
   */
  private fun askSound(ids: List<String>) {
    if (sounding != null || waiting.isEmpty()) return
    val isHapticsDone = queued.isEmpty() && active.values.all { it.tries > 0 }
    val sounds = ids.mapNotNull { id -> waiting[id]?.let { Sound(id, it.data?.soundVersion) } }
    val next =
        if (isHapticsDone) sounds.minByOrNull { dropped[it] ?: 0 }
        else sounds.firstOrNull { it.id == ids.first() && it !in dropped }
    if (next == null) return
    val timer = ++timers
    soundTimer = timer
    sounding = next
    send("get_audio", JSONObject().put("clipId", next.id).put("binary", true))
    wait(if (isOlder) Timing.REPLY_MS else Timing.SOUND_MS) { lateSound(timer) }
  }

  private fun lateSound(timer: Int) {
    val asked = sounding?.takeIf { soundTimer == timer } ?: return
    sounding = null
    val job = waiting[asked.id]
    if (job != null) {
      job.tries++
      if (job.tries >= Timing.TRIES) job.audio = Audio.Missing
      finish(asked.id)
    }
    fill()
  }

  private fun arm(id: String) {
    val timer = ++timers
    active[id]?.timer = timer
    wait(Timing.REPLY_MS) { late(id, timer) }
  }

  private fun late(id: String, timer: Int) {
    val job = active[id]?.takeIf { it.timer == timer } ?: return
    // The desktop answers in order: behind a sound, nothing is late yet.
    if (sounding != null && !isOlder) {
      arm(id)
      return
    }
    job.tries++
    job.asked.clear()
    if (job.tries < Timing.TRIES) {
      ask(id)
    } else {
      active.remove(id)
      // The older desktop never answers for a clip without haptics.
      if (isOlder && !job.hasData && job.waveform == null) {
        deliver(id, job, null, Audio.Silent)
      } else {
        held[id] = job.lastUpdate
        failed = failed + id
      }
    }
    fill()
  }

  /** Delivers the clip once all of it is here; with only the sound to come, it waits for that. */
  private fun finish(id: String) {
    val job = (active[id] ?: waiting[id])?.takeIf { it.hasData } ?: return
    val data = job.data
    var audio: Audio = Audio.Silent
    if (data != null && data.shape.lengthMs > 0) {
      if (isOlder) job.plain = job.waveform
      // The player stops counting at the clip's length: a longer rendering could not be stopped. The
      // SDK rounds in single precision, so its own can be 1 ms longer, which `fitted` cuts off.
      val longestMs = data.shape.lengthMs + 1
      if ((job.waveform?.timings?.sum() ?: 0) > longestMs) job.waveform = null
      if ((job.plain?.timings?.sum() ?: 0) > longestMs) job.plain = null
      if (job.waveform == null || job.plain == null) return
      val isHeld = data.soundVersion != null && data.soundVersion == versions[id]
      if ((dropped[Sound(id, data.soundVersion)] ?: 0) >= Timing.TRIES) job.audio = Audio.Missing
      val known = if (!data.hasSound) Audio.Silent else if (isHeld) Audio.Held else job.audio
      if (known == null) {
        if (active.remove(id) != null) {
          job.tries = 0
          waiting[id] = job
        }
        return
      }
      audio = known
    }
    active.remove(id)
    waiting.remove(id)
    deliver(id, job, data, audio)
  }

  private fun deliver(id: String, job: Job, data: ClipData?, audio: Audio) {
    held[id] = job.lastUpdate
    val playable = data?.takeIf { it.shape.lengthMs > 0 }
    val kept =
        onFetched(
            Fetched(
                id,
                playable,
                job.waveform.takeIf { playable != null },
                job.plain.takeIf { playable != null },
                audio,
                job.isUpdate))
    if (!kept) {
      failed = failed + id
      return
    }
    val version = playable?.soundVersion
    if (version == null) versions.remove(id) else versions[id] = version
    failed = failed - id
  }
}
