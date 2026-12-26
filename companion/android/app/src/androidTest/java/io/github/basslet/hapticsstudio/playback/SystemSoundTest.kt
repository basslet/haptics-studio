/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import android.Manifest
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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

  /** A 16 bit WAV file of silence. */
  private fun wav(name: String, seconds: Int, rate: Int = 8000, channels: Int = 1): SoundSource {
    val frame = channels * 2
    val data = seconds * rate * frame
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    header.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
    header.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort())
    header.putInt(rate).putInt(rate * frame).putShort(frame.toShort()).putShort(16)
    header.put("data".toByteArray()).putInt(data)
    val file = File(Device.context.cacheDir, name)
    file.outputStream().use { out ->
      out.write(header.array())
      val zeros = ByteArray(1 shl 16)
      for (at in 0 until data step zeros.size) out.write(zeros, 0, minOf(zeros.size, data - at))
    }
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

  /** The room above is for a busy phone. */
  private fun about(expected: Long, actual: Long) =
      assertTrue("$actual ms, expected about $expected", actual in expected - 50..expected + 1000)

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
    val track = track(voice)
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

  private fun track(voice: SoundVoice) = (voice as DecodedVoice).track()!!

  private fun <T> stream(voice: SoundVoice, ask: StreamVoice.() -> T): T =
      Device.onMain { (voice as StreamVoice).ask() }

  private fun request(gain: Int, listener: AudioManager.OnAudioFocusChangeListener) =
      AudioFocusRequest.Builder(gain)
          .setAudioAttributes(
              AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
          .setWillPauseWhenDucked(true)
          .setOnAudioFocusChangeListener(listener)
          .build()

  @Test
  fun aStoppedSoundGoesQuiet() {
    val voice = prepare(wav("quiet.wav", 2))!!
    Device.onMain { voice.play(null) {} }
    Thread.sleep(300)
    Device.onMain { voice.stop() }
    Thread.sleep(100)
    val at = Device.onMain { track(voice).head }
    Thread.sleep(500)
    assertEquals(at, Device.onMain { track(voice).head })
    Device.onMain { voice.release() }
  }

  @Test
  fun aStreamedSoundPlaysAndStops() {
    val voice = prepare(wav("streamed.wav", 31), lengthMs = 31_000)!!
    Device.onMain { voice.play(null) {} }
    // It starts late on a busy phone, so this waits for it to move.
    Device.until("the player to move") { stream(voice) { isPlaying && position > 200 } }
    Device.onMain { voice.stop() }
    assertEquals(false, stream(voice) { isPlaying })
    Device.onMain { voice.release() }
  }

  @Test
  fun aStreamedSoundIsHeardUpToItsTrim() {
    val voice = prepare(wav("trimmed-long.wav", 60), trimAt = 2.0, lengthMs = 31_000)!!
    heard(voice)
    val at = stream(voice) { position }
    assertTrue("done at $at ms of 2000", at in 1980..2500)
    assertEquals(false, stream(voice) { isPlaying })
    Device.onMain { voice.release() }
  }

  @Test
  fun aRepeatedStreamedSoundEndsAtItsTrim() {
    val voice = prepare(wav("trimmed-loop.wav", 60), trimAt = 0.4, lengthMs = 31_000)!!
    Device.onMain { voice.play(31_000) {} }
    Thread.sleep(2000)
    assertEquals(false, stream(voice) { isPlaying })
    Device.onMain { voice.stop() }
    Device.onMain { voice.release() }
  }

  @Test
  fun aLateTurnDoesNotShiftTheLaterOnes() {
    val voice = prepare(wav("drift.wav", 31), lengthMs = 31_000)!!
    Device.onMain { voice.play(1000) {} }
    /** When the turn that runs would have begun. */
    fun begun() = stream(voice) { System.currentTimeMillis() - position }
    Thread.sleep(600)
    val first = begun()
    Thread.sleep(300)
    // The main thread is busy when the first repeat is due.
    Device.onMain { Thread.sleep(700) }
    Thread.sleep(2000)
    val fourth = begun()
    Device.onMain { voice.stop() }
    Device.onMain { voice.release() }
    assertTrue("${fourth - first} ms after three turns", fourth - first in 2700..3300)
  }

  @Test
  fun aLongSoundWithAShortTrimIsDecodedUpToIt() {
    val source = wav("ten-minutes.wav", 600, rate = 48_000, channels = 2)
    try {
      // How long it takes says nothing here: the decoding is part of it.
      val ms = heard(prepare(source, trimAt = 0.5)!!)
      assertTrue("$ms ms", ms >= 450)
    } finally {
      File(source.path).delete()
    }
  }

  @Test
  fun preparingDoesNotWaitForTheDecodingAndAPressDoes() {
    val source = wav("thirty.wav", 30, rate = 48_000, channels = 2)
    val voice = prepare(source, lengthMs = 30_000)!! as DecodedVoice
    val madeAtOnce = voice.isMade
    var start = 0L
    Device.onMain {
      assertTrue(voice.play(null) {})
      start = System.currentTimeMillis()
    }
    Thread.sleep(500)
    val (head, ms) = Device.onMain { track(voice).head to System.currentTimeMillis() - start }
    Device.onMain { voice.stop() }
    Device.onMain { voice.release() }
    assertEquals("prepare waited for the decoding", false, madeAtOnce)
    // From the beginning: no more frames than the time since the press holds.
    assertTrue("$head frames after $ms ms", head in 1..(ms + 250) * 48)
  }

  @Test
  fun samplesTheTrackCannotTakeFailWhenItIsMade() {
    val focus =
        object : Voice.Focus {
          override fun request() = true

          override fun abandon() = Unit
        }
    val floats = Pcm(ByteArray(32_000), 8000, 1, AudioFormat.ENCODING_PCM_FLOAT)
    assertThrows(IllegalStateException::class.java) {
      TrackVoice(
          floats, 500, AudioAttributes.Builder().build(), focus, Handler(Looper.getMainLooper()))
    }
  }

  /** Also where no sound holds the focus: the audio mode says it. */
  @Test
  fun aCallIsAnInterruption() {
    var interrupted = false
    Device.onMain { sound.onInterrupted = { interrupted = true } }
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    // Only an app that may change the audio settings sets the mode; the shell may.
    automation.adoptShellPermissionIdentity(Manifest.permission.MODIFY_AUDIO_SETTINGS)
    try {
      audio.mode = AudioManager.MODE_RINGTONE
      Device.until("the interruption") { interrupted }
    } finally {
      audio.mode = AudioManager.MODE_NORMAL
      automation.dropShellPermissionIdentity()
    }
  }

  @Test
  fun unpluggedHeadphonesAreAnInterruption() {
    var interrupted = false
    Device.onMain { sound.onInterrupted = { interrupted = true } }
    // Only the system may send it, so root does; a phone has none.
    assumeTrue("needs root", Device.shell("which su").isNotBlank())
    Device.shell("su 0 am broadcast -a android.media.AUDIO_BECOMING_NOISY")
    Device.until("the interruption") { interrupted }
  }

  @Test
  fun hitsAfterOneAnotherKeepTheFocusAndOtherMusicOnlyDucks() {
    val changes = Collections.synchronizedList(mutableListOf<Int>())
    val music = request(AudioManager.AUDIOFOCUS_GAIN) { changes.add(it) }
    Device.onMain { audio.requestAudioFocus(music) }
    try {
      val voice = prepare(kick)!!
      repeat(5) {
        Device.onMain { voice.play(null) {} }
        Thread.sleep(100)
        Device.onMain { voice.stop() }
        Thread.sleep(100)
      }
      Device.until("the focus to come back") { AudioManager.AUDIOFOCUS_GAIN in changes }
      Thread.sleep(500)
      assertEquals(
          listOf(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK, AudioManager.AUDIOFOCUS_GAIN),
          changes.toList())
      Device.onMain { voice.release() }
    } finally {
      Device.onMain { audio.abandonAudioFocusRequest(music) }
    }
  }

  @Test
  fun aSoundThatOnlyDucksTheClipIsNoInterruption() {
    var interrupted = false
    sound.onInterrupted = { interrupted = true }
    val voice = prepare(kick)!!
    Device.onMain { voice.play(785) {} }
    val notification = request(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK) {}
    Device.onMain { audio.requestAudioFocus(notification) }
    Thread.sleep(1000)
    Device.onMain {
      voice.stop()
      audio.abandonAudioFocusRequest(notification)
    }
    assertEquals(false, interrupted)
  }

  @Test
  fun mutingIsReported() {
    var changes = 0
    Device.onMain { sound.onVolumeChange = { changes++ } }
    val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    try {
      audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
      Thread.sleep(500)
      var seen = changes
      audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
      Device.until("muted") { changes > seen && sound.isVolumeZero }
      seen = changes
      audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
      Device.until("unmuted") { changes > seen && !sound.isVolumeZero }
    } finally {
      audio.setStreamVolume(AudioManager.STREAM_MUSIC, before, 0)
    }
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
