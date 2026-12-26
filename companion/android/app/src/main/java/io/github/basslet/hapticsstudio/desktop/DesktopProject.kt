/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.model.Project
import io.github.basslet.hapticsstudio.playback.RenderedClip
import io.github.basslet.hapticsstudio.playback.SoundSource
import io.github.basslet.hapticsstudio.units.Shape
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** The clip that changed last; [atMs] is when all of the change was on the phone. */
data class Change(val clipId: String, val name: String, val atMs: Long)

/** The desktop's project, its clips, and which one is open. */
class DesktopProject(
    private val cache: ClipCache,
    private val wait: (ms: Int, then: () -> Unit) -> Unit,
    private val now: () -> Long,
    private val send: (event: String, fields: JSONObject) -> Unit,
    wantsEnvelopes: Boolean = false,
) {
  private val mutableProject = MutableStateFlow<Project?>(null)
  private val mutableClips = MutableStateFlow<Map<String, RenderedClip>>(emptyMap())
  private val mutableOpen = MutableStateFlow<String?>(null)
  private val mutableChange = MutableStateFlow<Change?>(null)
  private val mutableFailed = MutableStateFlow<Set<String>>(emptySet())

  private val mutableNoProject = MutableStateFlow(false)

  val project: StateFlow<Project?> = mutableProject.asStateFlow()

  /** The desktop has said that no project is open on it. */
  val hasNoProject: StateFlow<Boolean> = mutableNoProject.asStateFlow()

  /** By id; a clip is here only when all of it is on the phone. */
  val clips: StateFlow<Map<String, RenderedClip>> = mutableClips.asStateFlow()

  /** The clip the desktop has open, or the one picked here. */
  val openId: StateFlow<String?> = mutableOpen.asStateFlow()
  val lastChange: StateFlow<Change?> = mutableChange.asStateFlow()

  /** Clips of which something could not be loaded; see [loading]. */
  val failed: StateFlow<Set<String>> = mutableFailed.asStateFlow()

  /** A clip is new or changed: hand it to `Player.update`. */
  var onClip: ((RenderedClip) -> Unit)? = null

  /** Picks the desktop has not reported back yet. */
  private val picks = mutableListOf<String>()
  private var pickNumber = 0

  /** The desktop's last choice that the picks kept from being followed. */
  private var passedOver: String? = null

  /** Picked while the desktop could not be told. */
  private var pendingPick: String? = null
  private var isOlder = false

  /** Points and steps held, by clip, and the most of them all together. */
  private val weights = mutableMapOf<String, Int>()
  internal var heldLimit = Limits.HELD
  private val fetcher =
      Fetcher(wait, wantsEnvelopes, send, ::interest, ::hold) { mutableFailed.value = it }

  /** By clip; a clip is complete without one. */
  private val envelopes = mutableMapOf<String, AndroidPwle>()

  private fun has(id: String) = mutableProject.value?.clips?.any { it.clipId == id } == true

  /** The messages about the project; [Desktop] takes the others. */
  fun take(message: Message) {
    when (message) {
      is Message.ProjectArrived -> {
        val new = message.project
        // How a desktop answers while no project is open; an old project file may lack the id.
        if (new.id.isEmpty() && new.name.isEmpty() && new.clips.isEmpty()) close()
        else take(new, message.isOlder)
      }
      is Message.ClipReply -> fetcher.receiveClip(message.id, message.data)
      is Message.ClipUpdate ->
          if (has(message.id)) {
            envelopes.remove(message.id)
            fetcher.updated(message.id, message.data)
          }
      is Message.Envelope -> {
        keep(message.id, message.envelope)
        fetcher.receiveEnvelope(message.id)
      }
      is Message.Rendering ->
          fetcher.receiveRendering(message.id, message.waveform, message.plain)
      is Message.SoundReply -> fetcher.receiveSound(message.id, message.bytes)
      is Message.CurrentClip -> follow(message.id)
      Message.ProjectClose -> close()
      Message.AuthRequired,
      Message.AuthGranted,
      is Message.AuthResult,
      Message.TestPattern -> Unit
    }
  }

  /** What a screen shows about a clip's way to the phone. */
  fun loading(id: String): ClipLoading {
    if (id in mutableFailed.value) return ClipLoading.FAILED
    val clip = mutableClips.value[id] ?: return ClipLoading.LOADING
    return if (clip.sound == null) ClipLoading.NO_SOUND else ClipLoading.LOADED
  }

  /** Opens a clip here and, while [connected], on the desktop. */
  fun pick(id: String, connected: Boolean) {
    if (!has(id)) return
    mutableOpen.value = id
    pendingPick = id.takeUnless { connected }
    if (connected) {
      picks.add(id)
      send("set_current_clip", JSONObject().put("clipId", id))
      val number = ++pickNumber
      wait(Timing.PICK_MS) {
        if (number != pickNumber || picks.isEmpty()) return@wait
        picks.clear()
        // No echo came, as for a clip the desktop has just deleted.
        passedOver?.let(::follow)
      }
    }
    fetcher.fill()
  }

  /** The connection is gone; the clips stay. */
  fun unlink() {
    mutableNoProject.value = false
    // Not reported back: the desktop may never have heard of it.
    pendingPick = picks.lastOrNull() ?: pendingPick
    picks.clear()
    passedOver = null
    fetcher.reset()
  }

  fun remove() {
    mutableProject.value = null
    mutableClips.value = emptyMap()
    mutableOpen.value = null
    mutableChange.value = null
    weights.clear()
    envelopes.clear()
    picks.clear()
    pendingPick = null
    passedOver = null
    fetcher.forget()
    cache.clear()
  }

  private fun close() {
    remove()
    mutableNoProject.value = true
  }

  /**
   * The desktop's choice. While picks of this phone are on their way it is older than they are, or
   * one of them coming back.
   */
  private fun follow(id: String) {
    if (picks.isNotEmpty()) {
      if (picks.first() == id) picks.removeAt(0) else passedOver = id
      if (picks.isEmpty()) passedOver = null
      return
    }
    passedOver = null
    if (!has(id) || mutableOpen.value == id) return
    mutableOpen.value = id
    fetcher.fill()
  }

  private fun take(new: Project, isOlder: Boolean) {
    // What changed while nothing was heard of it has another envelope.
    for (clip in new.clips) {
      val before = mutableProject.value?.clipById(clip.clipId)
      if (before?.lastUpdate != clip.lastUpdate) envelopes.remove(clip.clipId)
    }
    // An updated desktop knows the same project better: trims, renderings without emphasis.
    if (new.id != mutableProject.value?.id || isOlder != this.isOlder) remove()
    this.isOlder = isOlder
    mutableProject.value = new
    mutableNoProject.value = false
    fetcher.isOlder = isOlder
    val names = new.clips.associate { it.clipId to it.name }
    fetcher.keep(names.keys)
    envelopes.keys.retainAll(names.keys)
    mutableClips.value.keys.filterNot { it in names }.forEach(::drop)
    mutableClips.value =
        mutableClips.value.mapValues { (id, clip) -> clip.copy(name = names.getValue(id)) }
    for (clip in new.clips) fetcher.want(clip.clipId, clip.lastUpdate)
    pendingPick?.takeIf { it in names }?.let { pick(it, connected = true) }
    pendingPick = null
    follow(new.currentClipId)
    if (mutableOpen.value?.let { it in names } == false) mutableOpen.value = null
    fetcher.fill()
  }

  /** The open clip, its neighbours, then the rest. */
  private fun interest(): List<String> {
    val ids = mutableProject.value?.clips?.map { it.clipId } ?: return emptyList()
    val open = ids.indexOf(mutableOpen.value)
    if (open < 0) return ids
    val near = listOf(open, (open + 1) % ids.size, (open + ids.size - 1) % ids.size).map { ids[it] }
    return (near + ids).distinct()
  }

  /** A clip that is here takes its envelope at once, one on its way when it arrives. */
  private fun keep(id: String, envelope: AndroidPwle?) {
    if (!has(id)) return
    val others = held() - (envelopes[id]?.size ?: 0)
    if (envelope == null || others + envelope.size > heldLimit) envelopes.remove(id)
    else envelopes[id] = envelope
    val old = mutableClips.value[id]?.takeUnless { fetcher.isFetching(id) } ?: return
    val clip = withEnvelope(old)
    if (clip == old) return
    mutableClips.value = mutableClips.value + (id to clip)
    onClip?.invoke(clip)
  }

  /** One longer than the clip is of another version of it, and could not be stopped. */
  private fun withEnvelope(clip: RenderedClip) =
      clip.copy(envelope = envelopes[clip.id]?.takeIf { it.durationMs <= clip.shape.lengthMs })

  private fun held() = weights.values.sum() + envelopes.values.sumOf { it.size }

  /**
   * Haptics and sound of a clip change here together. `false` when something of it could not be
   * loaded: then a clip that had a sound stays as it was.
   */
  private fun hold(fetched: Fetched): Boolean {
    val entry = mutableProject.value?.clips?.find { it.clipId == fetched.id } ?: return true
    val shape = fetched.data?.shape ?: Shape(0, emptyList(), emptyList(), emptyList())
    val weight =
        shape.amplitude.size +
            shape.frequency.size +
            (fetched.waveform?.timings?.size ?: 0) +
            (fetched.plain?.timings?.size ?: 0)
    if (held() - (weights[entry.clipId] ?: 0) + weight > heldLimit) return false
    val old = mutableClips.value[entry.clipId]
    val oldSound = old?.sound?.let { File(it.path) }
    val sound =
        when (val audio = fetched.audio) {
          is Audio.New -> cache.store(audio.bytes, oldSound)
          Audio.Held -> oldSound
          Audio.Silent,
          Audio.Missing -> null
        }
    val complete = sound != null || fetched.audio == Audio.Silent
    if (!complete && oldSound != null) return false
    val clip =
        RenderedClip(
            id = entry.clipId,
            name = entry.name,
            shape = shape,
            waveform = fetched.waveform,
            withoutEmphasis = fetched.plain,
            sound = sound?.let { SoundSource(it.path, inAssets = false) },
            trimAt = fetched.data?.trimAt,
        ).let(::withEnvelope)
    weights[entry.clipId] = weight
    if (clip == old) return complete
    mutableClips.value = mutableClips.value + (clip.id to clip)
    onClip?.invoke(clip)
    // Only now: the player reads the new file, and a running play holds the old one open.
    if (oldSound != null && oldSound != sound) cache.remove(oldSound)
    if (fetched.isUpdate) mutableChange.value = Change(clip.id, clip.name, now())
    return complete
  }

  private fun drop(id: String) {
    mutableClips.value[id]?.sound?.let { cache.remove(File(it.path)) }
    mutableClips.value = mutableClips.value - id
    weights.remove(id)
    envelopes.remove(id)
    if (mutableChange.value?.clipId == id) mutableChange.value = null
  }
}
