/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The real [SystemSound]: what it reads, when it reports, and what the system tells it. */
class SystemSoundTest {
  private val sound = SystemSound(Device.context)
  private val audio = Device.context.getSystemService(AudioManager::class.java)
  private val kick = SoundSource("clips/kick.wav", inAssets = true)

  @After
  fun close() {
    sound.close()
  }

  /** A mono 16 bit WAV file of silence. */
  private fun wav(name: String, seconds: Int): SoundSource {
    val rate = 8000
    val data = seconds * rate * 2
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    header.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
    header.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
    header.putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
    header.put("data".toByteArray()).putInt(data)
    val file = File(Device.context.cacheDir, name)
    file.writeBytes(header.array() + ByteArray(data))
    return SoundSource(file.path, inAssets = false)
  }

  private fun prepare(source: SoundSource, trimAt: Double? = null, lengthMs: Int = 500) =
      Device.onMain { sound.prepare(source, trimAt, lengthMs) }

  /** The milliseconds until a play that is not repeated reports that it is over. */
  private fun heard(voice: SoundVoice): Long {
    var doneAt = 0L
    val start = System.currentTimeMillis()
    Device.onMain { assertTrue(voice.play(null) { doneAt = System.currentTimeMillis() }) }
    Device.until("done", 40_000) { doneAt != 0L }
    return doneAt - start
  }

  private fun about(expected: Long, actual: Long) =
      assertTrue("$actual ms, expected about $expected", actual in expected - 50..expected + 500)

  @Test
  fun everyDemoSoundIsRead() {
    for (demo in ClipLibrary(Device.context.assets).demos) {
      assertNotNull(demo.id, prepare(demo.sound!!, lengthMs = demo.shape.lengthMs))
    }
  }

  @Test
  fun aPlayIsReportedOnceHeardAlsoTheNextOne() {
    val voice = prepare(wav("one.wav", 1))!!
    about(1000, heard(voice))
    about(1000, heard(voice))
    Device.onMain { voice.release() }
  }

  @Test
  fun aTrimmedSoundEndsAtItsTrim() {
    about(400, heard(prepare(wav("trimmed.wav", 2), trimAt = 0.4)!!))
  }

  @Test
  fun aRepeatedSoundNeverReportsAndStops() {
    val voice = prepare(wav("loop.wav", 1), lengthMs = 200)!!
    var done = false
    Device.onMain { voice.play(200) { done = true } }
    Thread.sleep(1500)
    Device.onMain { voice.stop() }
    assertEquals(false, done)
    // And it plays again, also after a repeat.
    about(1000, heard(voice))
    Device.onMain { voice.release() }
  }

  /** Plays for [ms] and returns the frames played by then, and where the loop was set. */
  private fun played(voice: SoundVoice, everyMs: Int?, ms: Long): Pair<Int, Int> {
    val track = voice as TrackVoice
    Device.onMain { voice.play(everyMs) {} }
    Thread.sleep(ms)
    return Device.onMain { track.head to track.loopEnd }.also { Device.onMain { voice.stop() } }
  }

  @Test
  fun theTrackPlaysAndARepeatStartsOverAtTheClipsLength() {
    // 8000 frames a second. One second of sound in a clip of 200 ms is cut at frame 1600.
    val cut = prepare(wav("cut.wav", 1), lengthMs = 200)!!
    val (cutHead, cutEnd) = played(cut, 200, 1600)
    assertEquals(1600, cutEnd)
    assertTrue("it did not repeat: $cutHead", cutHead > 8000)
    // The next press starts from the beginning and plays it whole, once.
    val (head, end) = played(cut, null, 500)
    assertEquals(0, end)
    assertTrue("$head", head in 1..7000)
    Device.onMain { cut.release() }
    // 100 ms of sound in a clip of 500 ms goes on as silence up to frame 4000.
    val filled = prepare(wav("filled.wav", 1), trimAt = 0.1, lengthMs = 500)!!
    val (filledHead, filledEnd) = played(filled, 500, 1200)
    assertEquals(4000, filledEnd)
    assertTrue("it did not repeat: $filledHead", filledHead > 4000)
    Device.onMain { filled.release() }
  }

  @Test
  fun aSoundOverThirtySecondsIsStreamed() {
    val voice = prepare(wav("long.wav", 31), lengthMs = 31_000)!!
    assertEquals("StreamVoice", voice.javaClass.simpleName)
    var done = false
    Device.onMain { voice.play(31_000) { done = true } }
    Thread.sleep(500)
    Device.onMain { voice.stop() }
    Device.onMain { voice.release() }
    assertEquals(false, done)
  }

  @Test
  fun whatCannotBeReadIsNull() {
    val garbage = File(Device.context.cacheDir, "garbage.wav")
    garbage.writeBytes(ByteArray(100) { it.toByte() })
    assertNull(prepare(SoundSource(garbage.path, inAssets = false)))
    assertNull(prepare(SoundSource("clips/none.wav", inAssets = true)))
    assertNull(prepare(wav("empty.wav", 0)))
  }

  @Test
  fun losingTheAudioFocusIsAnInterruption() {
    var interrupted = false
    sound.onInterrupted = { interrupted = true }
    val voice = prepare(kick)!!
    Device.onMain { voice.play(785) {} }
    val other =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setOnAudioFocusChangeListener {}
            .build()
    // Another request of the same app takes the focus, as a call would.
    Device.onMain { audio.requestAudioFocus(other) }
    Device.until("the interruption") { interrupted }
    Device.onMain {
      voice.stop()
      audio.abandonAudioFocusRequest(other)
    }
  }

  @Test
  fun theMediaVolumeAtZeroIsReported() {
    val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    var changes = 0
    sound.onVolumeChange = { changes++ }
    try {
      audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
      Device.until("zero") { changes > 0 && sound.isVolumeZero }
      val seen = changes
      audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
      Device.until("not zero") { changes > seen && !sound.isVolumeZero }
    } finally {
      audio.setStreamVolume(AudioManager.STREAM_MUSIC, before, 0)
    }
  }
}
