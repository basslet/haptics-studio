/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.phonehapticstest

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

private const val RATE = 48_000

/** The clip's sound: silence as long as the clip, with a click at each onset, in a static track. */
class Sound(clip: Clip) {
  private val frames = (clip.lengthMs * RATE / 1000).toInt()
  private val track =
      AudioTrack.Builder()
          .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
          .setAudioFormat(
              AudioFormat.Builder()
                  .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                  .setSampleRate(RATE)
                  .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                  .build())
          .setBufferSizeInBytes(frames * 2)
          .setTransferMode(AudioTrack.MODE_STATIC)
          .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
          .build()

  init {
    track.write(samples(clip), 0, frames)
  }

  /** 8 ms of a 2 kHz tone that dies away, at each onset. */
  private fun samples(clip: Clip): ShortArray {
    val samples = ShortArray(frames)
    for ((ms, strength) in clip.onsets()) {
      val first = (ms * RATE / 1000).toInt()
      for (i in 0 until minOf(RATE * 8 / 1000, frames - first)) {
        val t = i.toDouble() / RATE
        val value = 0.8 * strength * sin(2 * PI * 2000 * t) * exp(-t / 0.002)
        samples[first + i] = (value * Short.MAX_VALUE).roundToInt().toShort()
      }
    }
    return samples
  }

  /** From the start, cutting off what still plays. */
  fun play(repeats: Boolean) {
    // Pause, not stop: stopping lets a looping static track play its loop to the end.
    track.pause()
    track.reloadStaticData()
    track.setLoopPoints(0, if (repeats) frames else 0, if (repeats) -1 else 0)
    track.play()
  }

  fun release() {
    track.pause()
    track.release()
  }
}
