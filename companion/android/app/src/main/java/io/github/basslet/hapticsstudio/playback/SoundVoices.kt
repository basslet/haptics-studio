/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Handler

/** What every sound does around its playing: the audio focus, and the timers of one play. */
internal abstract class Voice(
    private val focus: Focus,
    protected val handler: Handler,
) : SoundVoice {
  /** The audio focus, asked for while a sound plays. */
  interface Focus {
    fun request(): Boolean

    fun abandon()
  }

  /** Starts it, and returns how long it takes to be heard once. */
  protected abstract fun begin(everyMs: Int?): Int

  protected abstract fun halt()

  /** A play that is not repeated has been heard. What still leaves the speaker is not cut. */
  protected open fun finish() = Unit

  protected abstract fun free()

  override fun play(everyMs: Int?, done: () -> Unit): Boolean {
    handler.removeCallbacksAndMessages(this)
    if (!focus.request()) return false
    val heardMs = begin(everyMs)
    if (everyMs == null) {
      after(heardMs) {
        finish()
        focus.abandon()
        done()
      }
    }
    return true
  }

  protected fun after(ms: Int, run: () -> Unit) {
    handler.postDelayed(run, this, ms.toLong())
  }

  override fun stop() {
    handler.removeCallbacksAndMessages(this)
    halt()
    focus.abandon()
  }

  override fun release() {
    handler.removeCallbacksAndMessages(this)
    free()
  }
}

/** A decoded sound. The audio system repeats it, cut or filled with silence to the period. */
internal class TrackVoice(
    pcm: Pcm,
    lengthMs: Int,
    attributes: AudioAttributes,
    focus: Voice.Focus,
    handler: Handler,
) : Voice(focus, handler) {
  private val rate = pcm.rate
  private val soundFrames = pcm.data.size / pcm.frameBytes
  private val track: AudioTrack

  init {
    val frames = maxOf(soundFrames, frames(lengthMs))
    track =
        AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(pcm.encoding)
                    .setSampleRate(rate)
                    .setChannelMask(
                        if (pcm.channels == 1) AudioFormat.CHANNEL_OUT_MONO
                        else AudioFormat.CHANNEL_OUT_STEREO)
                    .build())
            .setBufferSizeInBytes(frames * pcm.frameBytes)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
    // A static track takes its whole buffer before the first play, silence included.
    track.write(pcm.data.copyOf(frames * pcm.frameBytes), 0, frames * pcm.frameBytes)
  }

  private fun frames(ms: Int) = (ms.toLong() * rate / 1000).toInt()

  /** The frames played since the last start, repeats included, for the tests. */
  val head: Int
    get() = track.playbackHeadPosition

  /** Where the system was last told to start over, 0 for never, for the tests. */
  var loopEnd = 0
    private set

  override fun begin(everyMs: Int?): Int {
    // Pause, not stop: stopping lets a looping static track play its loop to the end.
    track.pause()
    track.reloadStaticData()
    val end = everyMs?.let { minOf(frames(it), track.bufferSizeInFrames) } ?: 0
    val set = track.setLoopPoints(0, end, if (end == 0) 0 else -1)
    loopEnd = if (set == AudioTrack.SUCCESS) end else 0
    track.play()
    return (soundFrames * 1000L + rate - 1).div(rate).toInt()
  }

  override fun halt() = track.pause()

  override fun free() = track.release()
}

/** A long sound, decoded as it plays. */
internal class StreamVoice(
    private val player: MediaPlayer,
    private val heardMs: Int,
    focus: Voice.Focus,
    handler: Handler,
) : Voice(focus, handler) {
  override fun begin(everyMs: Int?): Int {
    restart()
    if (everyMs != null) repeat(everyMs)
    return heardMs
  }

  private fun restart() {
    player.seekTo(0)
    player.start()
  }

  // shortcut: a timer in the app repeats a sound over 30 s, so it may drift from the haptics the
  // system repeats. Stream through an AudioTrack if that is heard.
  private fun repeat(everyMs: Int) {
    after(everyMs) {
      restart()
      repeat(everyMs)
    }
  }

  override fun halt() {
    if (player.isPlaying) player.pause()
  }

  /** A trimmed sound ends before its file does. */
  override fun finish() {
    if (heardMs < player.duration) halt()
  }

  override fun free() = player.release()
}
