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
import io.github.basslet.hapticsstudio.playback.RenderedClip
import io.github.basslet.hapticsstudio.playback.SystemMotor
import io.github.basslet.hapticsstudio.playback.envelopeLimits
import io.github.basslet.hapticsstudio.playback.play

/** How a clip is played: as the app decides, or by one method whatever the phone reports. */
internal enum class Way(val label: String) {
  APP("As the app"),
  ENVELOPE("Envelope"),
  WAVEFORM("Waveform"),
}

/** Plays single causes on the motor, past `Player`, and writes every start to the log. */
internal class HapticBench(context: Context) {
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
    vibrator.cancel()
  }

  fun play(clip: RenderedClip, way: Way, repeats: Boolean) {
    stop()
    log("${clip.id} ${if (repeats) "in a loop" else "once"}, ${clip.shape.lengthMs} ms")
    voice(clip, way)?.play(repeats)
  }

  /** The same clip every [periodMs] for [HITS_MS], as a turn of the ring plays it. */
  fun hits(clip: RenderedClip, way: Way, periodMs: Int, stopsBefore: Boolean) {
    stop()
    val count = HITS_MS / periodMs
    log("${clip.id}, $count hits every $periodMs ms, ${if (stopsBefore) "with" else "no"} stop before")
    val voice = voice(clip, way) ?: return
    val start = SystemClock.uptimeMillis() + periodMs
    for (hit in 0 until count) {
      val due = start + hit * periodMs
      timer.postAtTime(
          {
            val at = SystemClock.uptimeMillis()
            if (stopsBefore) voice.stop()
            voice.play(repeats = false)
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
    private const val HITS_MS = 2000
    private const val PAIR_HIT_MS = 20L
  }
}
