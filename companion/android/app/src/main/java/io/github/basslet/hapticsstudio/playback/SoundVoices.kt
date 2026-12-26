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
import android.media.MediaExtractor
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.FutureTask
import kotlin.concurrent.thread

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

  /** What is still to be heard when the time of a play is up. */
  protected open fun leftMs(): Int = 0

  protected abstract fun free()

  override fun play(everyMs: Int?, done: () -> Unit): Boolean {
    handler.removeCallbacksAndMessages(this)
    if (!focus.request()) return false
    val heardMs = begin(everyMs)
    if (everyMs == null) {
      whenHeard(heardMs) {
        finish()
        focus.abandon()
        done()
      }
    }
    return true
  }

  protected fun whenHeard(ms: Int, then: () -> Unit) {
    after(ms) {
      val left = leftMs()
      if (left > 0) whenHeard(left, then) else then()
    }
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
    val bytes = frames * pcm.frameBytes
    val written = track.write(pcm.data.copyOf(bytes), 0, bytes)
    if (written != bytes) track.release()
    check(written == bytes) { "the track did not take the sound" }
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

/**
 * A decoded sound, ready once [worker] has made it. A press that comes sooner waits for it, or
 * makes it itself when [worker] has not begun. [extractor] is closed when it has been made.
 */
internal class DecodedVoice(
    private val worker: ExecutorService,
    extractor: MediaExtractor,
    make: () -> TrackVoice?,
) : SoundVoice {
  @Volatile private var released = false
  private val task = FutureTask {
    try {
      if (released) null else make()
    } finally {
      extractor.release()
    }
  }

  init {
    worker.execute(task)
  }

  /** Whether the decoding is over, for the tests. */
  val isMade: Boolean
    get() = task.isDone

  /** Waits for it; `null` when the sound cannot be read. */
  fun track(): TrackVoice? {
    task.run()
    return try {
      task.get()
    } catch (e: ExecutionException) {
      Log.w("DecodedVoice", "A sound cannot be read: ${e.cause?.javaClass?.simpleName}")
      null
    }
  }

  override fun awaitReady() = track() != null

  override fun whenReady(then: (Boolean) -> Unit) {
    if (task.isDone) return then(awaitReady())
    val caller = Handler(Looper.myLooper()!!)
    // A thread of its own: the worker may be busy with another sound before this one.
    thread {
      val ready = awaitReady()
      caller.post { then(ready) }
    }
  }

  override fun play(everyMs: Int?, done: () -> Unit) = track()?.play(everyMs, done) == true

  override fun stop() {
    // What is not made yet does not play.
    if (task.isDone) track()?.stop()
  }

  override fun release() {
    released = true
    val free = Runnable { track()?.release() }
    if (worker.isShutdown) free.run() else worker.execute(free)
  }
}

/** A long sound, decoded as it plays. */
internal class StreamVoice(
    private val player: MediaPlayer,
    private val heardMs: Int,
    focus: Voice.Focus,
    handler: Handler,
) : Voice(focus, handler) {
  override fun begin(everyMs: Int?): Int {
    val start = SystemClock.uptimeMillis()
    restart()
    if (everyMs != null) turn(start, everyMs, 1)
    return heardMs
  }

  /** Where it is in the file, and whether it moves, for the tests. */
  val position: Int
    get() = player.currentPosition

  val isPlaying: Boolean
    get() = player.isPlaying

  private fun restart() {
    player.seekTo(0)
    player.start()
  }

  // shortcut: a timer in the app repeats a sound over 30 s, so it may drift from the haptics the
  // system repeats, and each turn starts a little late. Stream through an AudioTrack if that is
  // heard.
  private fun turn(start: Long, everyMs: Int, next: Int) {
    if (heardMs < everyMs) whenHeard(heardMs, ::halt)
    // Counted from the start, so that one late turn does not shift those after it.
    handler.postAtTime(
        {
          restart()
          turn(start, everyMs, next + 1)
        },
        this,
        start + next.toLong() * everyMs)
  }

  override fun halt() {
    if (player.isPlaying) player.pause()
  }

  /** It starts a little late, so the player, not the clock, says how far it is. */
  override fun leftMs() = if (player.isPlaying) heardMs - player.currentPosition else 0

  /** A trimmed sound ends before its file does. */
  override fun finish() {
    if (heardMs < player.duration) halt()
  }

  override fun free() = player.release()
}
