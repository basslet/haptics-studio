/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import android.os.Handler
import android.os.Looper
import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.model.AndroidWaveform
import io.github.basslet.hapticsstudio.units.Command
import io.github.basslet.hapticsstudio.units.Constants
import io.github.basslet.hapticsstudio.units.Limits
import io.github.basslet.hapticsstudio.units.Method
import io.github.basslet.hapticsstudio.units.Settings
import io.github.basslet.hapticsstudio.units.Simpler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private fun onMain(ms: Int, then: () -> Unit) {
  // Nothing cancels this; a play that is over is told apart by its number.
  Handler(Looper.getMainLooper()).postDelayed(then, ms.toLong())
}

/**
 * Plays what `PlayLogic` commands. It holds no rule about modes. To be used on the main thread.
 *
 * [wait] calls `then` after `ms`.
 */
class Player(
    private val motor: Motor,
    private val sound: Sound,
    private val wait: (ms: Int, then: () -> Unit) -> Unit = ::onMain,
) {
  /** A clip with its motor and sound made ready. */
  private class Ready(
      val clip: RenderedClip,
      val motor: MotorVoice?,
      /** The clip as designed, held beside [motor] while a simpler phone is played. */
      val designed: MotorVoice?,
      val sound: SoundVoice?,
  )

  private enum class Half { HAPTICS, SOUND }

  /** The simpler phone to play like, or `null`. A running play keeps what it began with. */
  var simpler: Settings? = null
    set(value) {
      val before = field
      field = value
      ready =
          ready.mapValues { (_, old) ->
            val designed = if (before == null) old.motor else old.designed
            Ready(
                old.clip,
                motorVoice(old.clip, value),
                designed.takeIf { value != null },
                old.sound)
          }
      tellEmphasis()
    }

  /** Haptics and sound of the last start are both over: send `Ended` to `PlayLogic`. */
  var onEnded: (() -> Unit)? = null

  /** A start is now heard and felt: at once, or once its sound is decoded. */
  var onStarted: (() -> Unit)? = null

  /** The system cut the running play off: send `Leave` to `PlayLogic`. */
  var onCut: (() -> Unit)? = null

  private val soundThere = MutableStateFlow(false)
  private val volumeZero = MutableStateFlow(sound.isVolumeZero)

  /** Whether the open clip has a sound that can be read. */
  val hasSound: StateFlow<Boolean> = soundThere.asStateFlow()
  val isVolumeZero: StateFlow<Boolean> = volumeZero.asStateFlow()

  private val emphasisOut = MutableStateFlow(false)

  /** Whether the open clip has emphasis that a press does not play. */
  val leavesEmphasisOut: StateFlow<Boolean> = emphasisOut.asStateFlow()
  private val designedEmphasisOut = MutableStateFlow(false)

  /** The same for a press on As designed, which differs while a simpler phone is played. */
  val designedLeavesEmphasisOut: StateFlow<Boolean> = designedEmphasisOut.asStateFlow()
  val hasHaptics: Boolean
    get() = motor.isAvailable
  val hasFrequency: Boolean
    get() = motor.hasFrequency

  /** Whether a press on As designed plays the ready clip [id] as an envelope. */
  fun playsEnvelope(id: String): Boolean {
    val there = ready[id] ?: return false
    return (if (simpler == null) there.motor else there.designed)?.leavesEmphasisOut == true
  }

  /** The least time between two hits of Scroll: longer where the open clip plays as a waveform. */
  val minHitGapMs: Int
    get() =
        if (ready[openId]?.motor?.leavesEmphasisOut == false) Constants.minWaveformHitGapMs
        else Constants.minHitGapMs

  /** The open clip and its neighbours, by id. */
  private var ready: Map<String, Ready> = emptyMap()
  private var openId: String? = null
  private var running: Ready? = null

  /** Counts the plays, so that what an earlier one still reports is not taken for this one. */
  private var playNumber = 0

  /** What the running play still waits for before it has ended. */
  private val waiting = mutableSetOf<Half>()

  init {
    sound.onInterrupted = ::cut
    sound.onVolumeChange = { volumeZero.value = sound.isVolumeZero }
  }

  /**
   * Makes a clip and its neighbours ready to be pressed. Opening another clip stops the one that
   * plays.
   */
  fun open(clip: RenderedClip, neighbours: List<RenderedClip> = emptyList()) {
    if (clip.id != openId) stop()
    openId = clip.id
    val before = ready
    ready =
        (listOf(clip) + neighbours)
            .distinctBy { it.id }
            .associate { it.id to (before[it.id]?.takeIf { old -> old.clip == it } ?: load(it)) }
    retire(before.values)
    soundThere.value = ready[clip.id]?.sound != null
    tellEmphasis()
    // Not every way the volume changes is reported.
    volumeZero.value = sound.isVolumeZero
  }

  /**
   * The clip was edited: haptics and sound are read again, also when only a file changed. A running
   * play ends as it began.
   */
  fun update(clip: RenderedClip) {
    val old = ready[clip.id] ?: return
    ready = ready + (clip.id to load(clip))
    retire(listOf(old))
    if (clip.id == openId) soundThere.value = ready[clip.id]?.sound != null
    tellEmphasis()
  }

  /** Every start cuts off the play that runs. [asDesigned] leaves the simpler phone out. */
  fun perform(
      command: Command,
      repeats: Boolean,
      asDesigned: Boolean = false,
      hapticsCutMs: Int? = null,
  ) {
    stop()
    if (command != Command.START) return
    val next = ready[openId] ?: return
    if (next.clip.shape.lengthMs == 0) return
    val number = ++playNumber
    val motorVoice = if (asDesigned && simpler != null) next.designed else next.motor
    running = Ready(next.clip, motorVoice, null, next.sound)
    waiting.addAll(Half.entries)
    val voice = next.sound
    if (voice == null) begin(null, repeats, number, hapticsCutMs)
    else {
      // Before the motor starts, so that haptics and sound begin together.
      voice.whenReady { ready ->
        if (number == playNumber) begin(voice.takeIf { ready }, repeats, number, hapticsCutMs)
      }
    }
  }

  private fun begin(voice: SoundVoice?, repeats: Boolean, number: Int, hapticsCutMs: Int?) {
    val now = running ?: return
    val lengthMs = now.clip.shape.lengthMs
    soundThere.value = voice != null
    onStarted?.invoke()
    now.motor?.play(repeats, hapticsCutMs)
    val heard = voice?.play(if (repeats) lengthMs else null) { over(Half.SOUND, number) } == true
    if (repeats) return
    // A clip is as long as its haptics, also where there is no motor.
    wait(lengthMs) { over(Half.HAPTICS, number) }
    if (!heard) over(Half.SOUND, number)
  }

  /** Stops, and frees every sound. */
  fun close() {
    stop()
    val before = ready
    ready = emptyMap()
    openId = null
    retire(before.values)
    soundThere.value = false
    tellEmphasis()
  }

  /** Not while a play runs: it keeps what it began with. */
  private fun tellEmphasis() {
    if (running != null) return
    val open = ready[openId]
    fun leftOut(voice: MotorVoice?) =
        voice?.leavesEmphasisOut == true && open?.clip?.shape?.emphasis?.isNotEmpty() == true
    emphasisOut.value = leftOut(open?.motor)
    designedEmphasisOut.value = leftOut(if (simpler == null) open?.motor else open?.designed)
  }

  private fun over(half: Half, number: Int) {
    val ended = running
    if (number != playNumber || ended == null) return
    waiting.remove(half)
    if (waiting.isNotEmpty()) return
    running = null
    retire(listOf(ended))
    tellEmphasis()
    onEnded?.invoke()
  }

  private fun stop() {
    val stopped = running ?: return
    running = null
    waiting.clear()
    playNumber++
    stopped.motor?.stop()
    stopped.sound?.stop()
    retire(listOf(stopped))
    tellEmphasis()
  }

  private fun cut() {
    if (running == null) return
    stop()
    onCut?.invoke()
  }

  /** Frees the sounds that are neither ready nor playing any more. */
  private fun retire(old: Collection<Ready>) {
    val kept = (ready.values + listOfNotNull(running)).mapNotNull { it.sound }.toSet()
    old.mapNotNull { it.sound }.filterNot { it in kept }.forEach { it.release() }
  }

  private fun load(clip: RenderedClip) =
      Ready(
          clip,
          motorVoice(clip, simpler),
          if (simpler == null) null else motorVoice(clip, null),
          clip.sound?.let { sound.prepare(it, clip.trimAt, clip.shape.lengthMs) },
      )

  private fun motorVoice(clip: RenderedClip, simpler: Settings?): MotorVoice? {
    val lengthMs = clip.shape.lengthMs
    if (lengthMs == 0) return null
    return rendering(clip, simpler)?.let { motor.prepare(it, envelope(clip, simpler), lengthMs) }
  }

  /** A simpler phone has one only if it is given envelopes. */
  private fun envelope(clip: RenderedClip, settings: Settings?): AndroidPwle? =
      when {
        settings == null -> clip.envelope
        settings.method == Method.ENVELOPE ->
            clip.envelope?.let { Simpler.envelope(it, settings) }
        else -> null
      }

  /** A phone without emphasis starts from the rendering without it. */
  private fun rendering(clip: RenderedClip, settings: Settings?): AndroidWaveform? {
    if (settings == null) return clip.waveform
    val source = if (Limits(settings).emphasis) clip.waveform else clip.withoutEmphasis
    return source?.let { Simpler.waveform(it, settings) }
  }
}
