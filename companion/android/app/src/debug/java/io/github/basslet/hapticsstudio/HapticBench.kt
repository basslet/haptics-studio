/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibratorManager
import android.util.Log
import io.github.basslet.hapticsstudio.model.AndroidWaveform
import io.github.basslet.hapticsstudio.playback.MotorVoice
import io.github.basslet.hapticsstudio.playback.Player
import io.github.basslet.hapticsstudio.playback.RenderedClip
import io.github.basslet.hapticsstudio.playback.SystemMotor
import io.github.basslet.hapticsstudio.playback.envelopeLimits
import io.github.basslet.hapticsstudio.playback.play
import io.github.basslet.hapticsstudio.units.Command

/** How a clip is played: as the app decides, or by one method whatever the phone reports. */
internal enum class Way(val label: String) {
  APP("As the app"),
  ENVELOPE("Envelope"),
  WAVEFORM("Waveform"),
}

/** Plays single causes on the motor and writes every start to the log. */
internal class HapticBench(context: Context, private val player: Player) {
  private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
  private val limits = envelopeLimits(vibrator)
  private val motors =
      mapOf(
          Way.APP to SystemMotor(vibrator),
          // Points as close together as the clip has them.
          Way.ENVELOPE to SystemMotor(vibrator, limits?.copy(minPointDurationMs = 1)),
          Way.WAVEFORM to SystemMotor(vibrator, null),
      )
  private val timer = Handler(Looper.getMainLooper())

  /** The ways that differ on this phone. */
  val ways = if (limits != null) Way.entries else listOf(Way.APP)

  fun stop() {
    timer.removeCallbacksAndMessages(null)
    player.perform(Command.STOP, repeats = false)
    vibrator.cancel()
  }

  fun play(clip: RenderedClip, way: Way, repeats: Boolean) {
    stop()
    log("${clip.id} ${if (repeats) "in a loop" else "once"}, ${clip.shape.lengthMs} ms")
    voice(clip, way)?.play(repeats)
  }

  /** The motor alone, past [Player]: the same clip every [periodMs]. */
  fun hits(clip: RenderedClip, way: Way, periodMs: Int, stopsBefore: Boolean) {
    stop()
    log("${clip.id}, $HITS hits every $periodMs ms, ${if (stopsBefore) "with" else "no"} stop before")
    val voice = voice(clip, way) ?: return
    repeated(periodMs) {
      if (stopsBefore) voice.stop()
      voice.play(repeats = false)
    }
  }

  /** What a turn of the ring plays every [periodMs]: through [Player], with the clip's sound. */
  fun ring(clip: RenderedClip, periodMs: Int) {
    stop()
    player.open(clip)
    val sound = if (player.hasSound.value) "with" else "no"
    log("${clip.id}, $HITS hits every $periodMs ms as the ring, $sound sound")
    repeated(periodMs) { player.perform(Command.START, repeats = false, asDesigned = true) }
  }

  private fun repeated(periodMs: Int, play: () -> Unit) {
    val start = SystemClock.uptimeMillis() + LEAD_MS
    for (hit in 0 until HITS) {
      val due = start + hit * periodMs
      timer.postAtTime(
          {
            val at = SystemClock.uptimeMillis()
            play()
            log("hit ${hit + 1} ${at - due} ms late, called for ${SystemClock.uptimeMillis() - at} ms")
          },
          due)
    }
  }

  /** Two hits with [between], 0 to 255, for [gapMs] between them, past the app's rules. */
  fun pair(gapMs: Int, between: Int) {
    stop()
    log("two hits of $PAIR_HIT_MS ms, $gapMs ms at $between between them")
    vibrator.play(
        AndroidWaveform(
            intArrayOf(255, between, 255),
            longArrayOf(PAIR_HIT_MS, gapMs.toLong(), PAIR_HIT_MS)),
        -1)
  }

  private fun voice(clip: RenderedClip, way: Way): MotorVoice? {
    val voice =
        clip.waveform?.let { motors.getValue(way).prepare(it, clip.envelope, clip.shape.lengthMs) }
    log(
        when (voice?.leavesEmphasisOut) {
          null -> "${way.label}: nothing to play"
          true -> "${way.label}: an envelope"
          false -> "${way.label}: a waveform"
        })
    return voice
  }

  private fun log(line: String) {
    Log.i("HapticTest", line)
  }

  companion object {
    val PERIODS_MS = listOf(200, 150, 100, 80, 64, 50)
    val GAPS_MS = listOf(10, 15, 20, 30, 50)
    /** The system's record keeps the last 20 vibrations one by one. */
    private const val HITS = 20
    /** Until the sound is decoded. */
    private const val LEAD_MS = 500
    private const val PAIR_HIT_MS = 20L
  }
}
