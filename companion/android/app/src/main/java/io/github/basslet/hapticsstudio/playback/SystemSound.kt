/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** Longer sounds are streamed, not decoded ahead. */
private const val DECODED_UP_TO_MS = 30_000

/** The focus is kept this long after a stop, so that other apps' sound does not jump between hits. */
private const val FOCUS_LINGER_MS = 1000L

/** Android sends it when a stream is muted or unmuted, but gives it no public name. */
private const val STREAM_MUTE_CHANGED = "android.media.STREAM_MUTE_CHANGED_ACTION"
private const val TAG = "SystemSound"

/**
 * The phone's loudspeaker or headphones, at the media volume. It listens for the system until
 * [close].
 */
class SystemSound(context: Context) : Sound, AutoCloseable {
  private val context = context.applicationContext
  private val audio = context.getSystemService(AudioManager::class.java)
  private val handler = Handler(Looper.getMainLooper())
  private val attributes =
      AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build()

  /** Decodes one sound after the other, off the main thread. */
  private val worker = Executors.newSingleThreadExecutor()

  override var onInterrupted: (() -> Unit)? = null
  override var onVolumeChange: (() -> Unit)? = null
  override val isVolumeZero: Boolean
    get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0

  // Other apps go on more quietly. A loss that only asks to duck is no interruption.
  private val focusRequest =
      AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
          .setAudioAttributes(attributes)
          .setOnAudioFocusChangeListener(
              { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                  onInterrupted?.invoke()
                }
              },
              handler)
          .build()

  private val giveFocusBack = Runnable { audio.abandonAudioFocusRequest(focusRequest) }

  private val focus =
      object : Voice.Focus {
        override fun request(): Boolean {
          handler.removeCallbacks(giveFocusBack)
          return audio.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }

        override fun abandon() {
          handler.removeCallbacks(giveFocusBack)
          handler.postDelayed(giveFocusBack, FOCUS_LINGER_MS)
        }
      }

  private val broadcasts =
      object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
          when (intent.action) {
            AudioManager.ACTION_AUDIO_BECOMING_NOISY -> onInterrupted?.invoke()
            STREAM_MUTE_CHANGED -> onVolumeChange?.invoke()
          }
        }
      }

  private val volume =
      object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
          onVolumeChange?.invoke()
        }
      }

  /** A call holds no focus against a clip without sound; the audio mode says that one is on. */
  private val calls =
      AudioManager.OnModeChangedListener { mode ->
        if (mode != AudioManager.MODE_NORMAL) onInterrupted?.invoke()
      }

  /** Each output has its own volume. */
  private val outputs =
      object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
          onVolumeChange?.invoke()
        }

        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
          onVolumeChange?.invoke()
        }
      }

  init {
    ContextCompat.registerReceiver(
        this.context,
        broadcasts,
        IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY).apply {
          addAction(STREAM_MUTE_CHANGED)
        },
        ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    // The volumes are system settings; this also fires for others, which changes nothing.
    this.context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, volume)
    audio.registerAudioDeviceCallback(outputs, handler)
    audio.addOnModeChangedListener(this.context.mainExecutor, calls)
  }

  override fun close() {
    context.unregisterReceiver(broadcasts)
    context.contentResolver.unregisterContentObserver(volume)
    audio.unregisterAudioDeviceCallback(outputs)
    audio.removeOnModeChangedListener(calls)
    handler.removeCallbacks(giveFocusBack)
    giveFocusBack.run()
    worker.shutdown()
  }

  override fun prepare(source: SoundSource, trimAt: Double?, lengthMs: Int): SoundVoice? =
      try {
        read(source, trimAt?.takeIf { it > 0 }, lengthMs)
      } catch (e: IOException) {
        unreadable(e)
      } catch (e: RuntimeException) {
        // The media classes report a file they cannot read with various unchecked exceptions.
        unreadable(e)
      }

  private fun unreadable(e: Exception): SoundVoice? {
    Log.w(TAG, "A sound cannot be read: ${e.javaClass.simpleName}")
    return null
  }

  private fun read(source: SoundSource, trimAt: Double?, lengthMs: Int): SoundVoice? {
    val extractor = MediaExtractor()
    var handedOver = false
    try {
      if (source.inAssets) {
        context.assets.openFd(source.path).use { extractor.setDataSource(it) }
      } else {
        extractor.setDataSource(source.path)
      }
      val track = audioTrack(extractor) ?: return null
      val format = extractor.getTrackFormat(track)
      val durationMs = (format.getLong(MediaFormat.KEY_DURATION) / 1000).toInt()
      val heardMs = minOf(durationMs, trimAt?.let { (it * 1000).toInt() } ?: durationMs)
      if (heardMs <= 0 || format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) > 2) return null
      if (maxOf(heardMs, lengthMs) > DECODED_UP_TO_MS) return stream(source, heardMs)
      extractor.selectTrack(track)
      // Also where the file is longer than it says, no more than this is held.
      val endSeconds = minOf(trimAt ?: Double.MAX_VALUE, DECODED_UP_TO_MS / 1000.0)
      handedOver = true
      return DecodedVoice(worker, extractor) {
        decode(extractor, format, endSeconds)?.let {
          TrackVoice(it, lengthMs, attributes, focus, handler)
        }
      }
    } finally {
      if (!handedOver) extractor.release()
    }
  }

  private fun stream(source: SoundSource, heardMs: Int): SoundVoice {
    val player = MediaPlayer()
    try {
      player.setAudioAttributes(attributes)
      if (source.inAssets) {
        context.assets.openFd(source.path).use { player.setDataSource(it) }
      } else {
        player.setDataSource(source.path)
      }
      player.prepare()
    } catch (e: IOException) {
      player.release()
      throw e
    } catch (e: RuntimeException) {
      player.release()
      throw e
    }
    return StreamVoice(player, heardMs, focus, handler)
  }
}

private fun audioTrack(extractor: MediaExtractor): Int? =
    (0 until extractor.trackCount).firstOrNull {
      extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/")
    }

/** Whether [SystemSound] would take this file: it has a sound of one or two channels. */
internal fun readsAsSound(file: File): Boolean {
  val extractor = MediaExtractor()
  return try {
    extractor.setDataSource(file.path)
    val format = audioTrack(extractor)?.let(extractor::getTrackFormat)
    format != null &&
        format.getLong(MediaFormat.KEY_DURATION) >= 1000 &&
        format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) <= 2
  } catch (e: IOException) {
    false
  } catch (e: RuntimeException) {
    // The media classes report a file they cannot read with various unchecked exceptions.
    false
  } finally {
    extractor.release()
  }
}
