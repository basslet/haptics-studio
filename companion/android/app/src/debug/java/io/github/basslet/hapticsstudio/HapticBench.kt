/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.util.Range
import androidx.annotation.RequiresApi
import io.github.basslet.hapticsstudio.model.AndroidWaveform
import io.github.basslet.hapticsstudio.playback.FittedEnvelope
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
  EXACT("Envelope, exact strength"),
  BEFORE("Waveform, motor on to the end"),
  SHORT("Waveform, strong part only"),
}

/** The steps as the SDK gives them, silence as 1 of 255: how the app played before #147. */
private fun merged(wave: AndroidWaveform): AndroidWaveform {
  val steps = mutableListOf<Pair<Int, Long>>()
  for ((amplitude, ms) in wave.amplitudes.zip(wave.timings.toList())) {
    val last = steps.lastOrNull()
    if (last?.first == amplitude) steps[steps.lastIndex] = amplitude to last.second + ms
    else steps.add(amplitude to ms)
  }
  return AndroidWaveform(
      steps.map { it.first }.toIntArray(), steps.map { it.second }.toLongArray())
}

/** From the first to the last step of at least a fifth of the strongest. */
private fun strongPart(wave: AndroidWaveform): AndroidWaveform {
  val from = wave.amplitudes.max() / 5
  val kept = wave.amplitudes.indexOfFirst { it >= from }..wave.amplitudes.indexOfLast { it >= from }
  return AndroidWaveform(wave.amplitudes.sliceArray(kept), wave.timings.sliceArray(kept))
}

/** The acceleration from which Android counts a frequency as usable: 10 dB above what is felt. */
private const val USABLE_G = 0.085f

/** A sharpness as Android 16 turns it into a frequency: linear over the usable range. */
internal fun sharpnessHz(sharpness: Float, lowestHz: Float, highestHz: Float) =
    (lowestHz + sharpness * (highestHz - lowestHz)).coerceIn(lowestHz, highestHz)

/** The envelope as it is fitted, with the amplitude taken as drive instead of felt intensity. */
@RequiresApi(36)
private fun Vibrator.playExact(envelope: FittedEnvelope, repeats: Boolean, rangeHz: Range<Float>) {
  fun hz(sharpness: Float) = sharpnessHz(sharpness, rangeHz.lower, rangeHz.upper)
  val builder = VibrationEffect.WaveformEnvelopeBuilder()
  builder.setInitialFrequencyHz(hz(envelope.initialSharpness))
  envelope.points.forEach { builder.addControlPoint(it.amplitude, hz(it.frequency), it.durationMs) }
  val once = builder.build()
  vibrate(
      if (repeats) VibrationEffect.createRepeatingEffect(once) else once,
      VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA),
  )
}

/** Plays single causes on the motor and writes every start to the log. */
internal class HapticBench(context: Context, private val player: Player) {
  private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
  private val limits = envelopeLimits(vibrator)
  // Points as close together as the clip has them.
  private val closest = limits?.copy(minPointDurationMs = 1)
  private val motors = buildMap {
    put(Way.APP, SystemMotor(vibrator))
    put(Way.ENVELOPE, SystemMotor(vibrator, closest))
    put(Way.WAVEFORM, SystemMotor(vibrator, null))
    if (Build.VERSION.SDK_INT >= 36 && closest != null) {
      vibrator.frequencyProfile?.getFrequencyRange(USABLE_G)?.let { put(Way.EXACT, exact(it)) }
    }
  }
  private val timer = Handler(Looper.getMainLooper())

  /** The ways that differ on this phone. */
  val ways = (if (limits != null) motors.keys.toList() else listOf(Way.APP)) + Way.BEFORE + Way.SHORT

  @RequiresApi(36)
  private fun exact(rangeHz: Range<Float>): SystemMotor {
    log("${Way.EXACT.label}: ${rangeHz.lower} to ${rangeHz.upper} Hz")
    return SystemMotor(
        vibrator.hasVibrator(),
        vibrator.hasAmplitudeControl(),
        vibrator::play,
        vibrator::cancel,
        closest,
    ) { envelope, repeats ->
      vibrator.playExact(envelope, repeats, rangeHz)
    }
  }

  fun stop() {
    timer.removeCallbacksAndMessages(null)
    player.perform(Command.STOP, repeats = false)
    vibrator.cancel()
  }

  fun play(clip: RenderedClip, way: Way, repeats: Boolean) {
    stop()
    log("${clip.name} ${if (repeats) "in a loop" else "once"}, ${clip.shape.lengthMs} ms")
    voice(clip, way)?.play(repeats)
  }

  /** The motor alone, past [Player]: the same clip every [periodMs]. */
  fun hits(clip: RenderedClip, way: Way, periodMs: Int, stopsBefore: Boolean) {
    stop()
    log("${clip.name}, $HITS hits every $periodMs ms, ${if (stopsBefore) "with" else "no"} stop before")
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
    log("${clip.name}, $HITS hits every $periodMs ms as the ring, $sound sound")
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
    if (way == Way.BEFORE) return direct(clip, way) { it }
    if (way == Way.SHORT) return direct(clip, way, ::strongPart)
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

  private fun direct(
      clip: RenderedClip,
      way: Way,
      part: (AndroidWaveform) -> AndroidWaveform,
  ): MotorVoice? {
    val wave = part(merged(clip.waveform ?: return null))
    log("${way.label}: a waveform of ${wave.timings.sum()} ms")
    return object : MotorVoice {
      override val leavesEmphasisOut = false

      override fun play(repeats: Boolean) = vibrator.play(wave, if (repeats) 0 else -1)

      override fun stop() = vibrator.cancel()
    }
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
