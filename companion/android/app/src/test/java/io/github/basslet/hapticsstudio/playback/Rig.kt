/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.units.Command
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.PlayEvent
import io.github.basslet.hapticsstudio.units.PlayLogic
import io.github.basslet.hapticsstudio.units.Point
import io.github.basslet.hapticsstudio.units.Shape

/** A recorded motor and sound, and a clock the test moves. */
class Rig : Motor, Sound {
  private val calls = mutableListOf<String>()

  /** What was made ready, as "motor kick" and "sound kick.wav". */
  val prepared = mutableListOf<String>()
  val released = mutableListOf<String>()

  /** The shape of each [prepare], and whether it was allowed an envelope. */
  val shapes = mutableListOf<Shape>()
  val allowed = mutableListOf<Boolean>()
  val trims = mutableListOf<Double?>()

  /** The system's callback of every play of a sound, in order. */
  val soundDone = mutableListOf<() -> Unit>()
  var now = 0L
    private set

  private val timers = mutableListOf<Pair<Long, () -> Unit>>()

  override var isAvailable = true
  override var hasFrequency = false

  /** Clips that have no envelope this motor takes, by the name of their motor. */
  val waveformOnly = mutableSetOf<String>()
  override var isVolumeZero = false
  override var onVolumeChange: (() -> Unit)? = null
  override var onInterrupted: (() -> Unit)? = null

  /** Milliseconds a sound lasts, by its path; 100 when not named. */
  val soundMs = mutableMapOf<String, Int>()
  val unreadable = mutableSetOf<String>()
  var soundStarts = true

  /** Sounds that turn out unreadable only when a press waits for them. */
  val unready = mutableSetOf<String>()

  /** Sounds still being decoded, and the presses that wait for them. */
  val decoding = mutableSetOf<String>()
  val waitingForSound = mutableListOf<() -> Unit>()

  /** How many calls had been made when the last press waited for its sound. */
  var callsWhenReady: Int? = null

  val player by lazy { Player(this, this) { ms, then -> timers.add(now + ms to then) } }

  override fun prepare(shape: Shape, envelopeAllowed: Boolean): MotorVoice? {
    if (!isAvailable) return null
    shapes.add(shape)
    allowed.add(envelopeAllowed)
    val name = motorName(shape)
    val takes = hasFrequency && envelopeAllowed && name !in waveformOnly
    val heard = if (envelopeAllowed) name else "$name as waveform"
    prepared.add("motor $name")
    return object : MotorVoice {
      override val isEnvelope = takes

      override fun play(repeats: Boolean, firstMs: Int?) {
        // As the phone's motor does it: an envelope is never cut.
        val cut = if (firstMs != null && !takes) " first $firstMs" else ""
        calls.add("motor play $heard${if (repeats) " repeating" else ""}$cut")
      }

      override fun stop() {
        calls.add("motor stop $heard")
      }
    }
  }

  override fun prepare(source: SoundSource, trimAt: Double?, lengthMs: Int): SoundVoice? {
    val name = source.path
    if (name in unreadable) return null
    prepared.add("sound $name")
    trims.add(trimAt)
    return object : SoundVoice {
      override fun awaitReady(): Boolean {
        callsWhenReady = calls.size
        return name !in unready
      }

      override fun whenReady(then: (Boolean) -> Unit) {
        if (name in decoding) waitingForSound.add { then(awaitReady()) } else then(awaitReady())
      }

      override fun play(everyMs: Int?, done: () -> Unit): Boolean {
        if (!soundStarts) return false
        calls.add("sound play $name${everyMs?.let { " every $it" } ?: ""}")
        soundDone.add(done)
        if (everyMs == null) timers.add(now + (soundMs[name] ?: 100) to done)
        return true
      }

      override fun stop() {
        calls.add("sound stop $name")
      }

      override fun release() {
        released.add(name)
      }
    }
  }

  /** Moves the clock and fires what falls due, in order. */
  fun advance(ms: Long) {
    val end = now + ms
    while (true) {
      val next = timers.filter { it.first <= end }.minByOrNull { it.first } ?: break
      timers.remove(next)
      now = next.first
      next.second()
    }
    now = end
  }

  fun after(ms: Int, then: () -> Unit) {
    timers.add(now + ms to then)
  }

  /** The calls since the last time this was asked. */
  fun take(): List<String> = calls.toList().also { calls.clear() }
}

/** A clip whose recorded motor calls carry [name], which its shape holds without being felt. */
fun clip(
    name: String,
    ms: Int,
    sound: String? = "$name.wav",
    trimAt: Double? = null,
    motor: String = name,
) =
    PlayableClip(
        id = name,
        name = name,
        shape = Shape(ms, namedPoints(motor), emptyList(), emptyList()),
        sound = sound?.let { SoundSource(it, inAssets = false) },
        trimAt = trimAt,
    )

private fun namedPoints(name: String) =
    name.mapIndexed { i, letter -> Point(i * 256.0 + letter.code, 0.0) }

private fun motorName(shape: Shape) =
    shape.amplitude.map { (it.ms.toInt() % 256).toChar() }.joinToString("")

/** The Play screen as far as playing goes: [PlayLogic] in front of the [Player]. */
class Screen(private var mode: Mode, private val clip: PlayableClip, soundMs: Int? = null) {
  val rig = Rig()
  private var logic = PlayLogic(mode, clip.shape.lengthMs)
  var ended = 0
    private set

  init {
    if (soundMs != null) rig.soundMs["${clip.id}.wav"] = soundMs
    rig.player.onEnded = {
      ended++
      send(PlayEvent.Ended)
    }
    rig.player.onCut = { send(PlayEvent.Leave) }
    rig.player.open(clip)
  }

  fun send(event: PlayEvent) {
    val command: Command = logic.on(event, rig.now) ?: return
    rig.player.perform(command, repeats = mode == Mode.LOOP)
  }

  /** As the screen does it: leave, then the new mode's own logic. */
  fun change(to: Mode) {
    send(PlayEvent.Leave)
    mode = to
    logic = PlayLogic(to, clip.shape.lengthMs)
  }

  fun press() = send(PlayEvent.Press())

  fun release() = send(PlayEvent.Release())
}

val START = listOf("motor play kick", "sound play kick.wav")
val STOP = listOf("motor stop kick", "sound stop kick.wav")

/**
 * An envelope as the SDK renders it: silent at 0 ms with the frequency [start], then these points:
 * amplitude, frequency and the milliseconds from the one before.
 */
fun pwle(vararg points: Triple<Float, Float, Long>, start: Float = points[0].second) =
    (listOf(Triple(0f, start, 0L)) + points).let { all ->
      AndroidPwle(
          all.map { it.first }.toFloatArray(),
          all.map { it.second }.toFloatArray(),
          all.map { it.third }.toLongArray(),
      )
    }
