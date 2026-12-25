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
import java.io.IOException

/** Longer sounds are streamed, not decoded ahead. */
private const val DECODED_UP_TO_MS = 30_000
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

  override var onInterrupted: (() -> Unit)? = null
  override var onVolumeChange: (() -> Unit)? = null
  override val isVolumeZero: Boolean
    get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0

  private val focusRequest =
      AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
          .setAudioAttributes(attributes)
          .setOnAudioFocusChangeListener(
              { change -> if (change < 0) onInterrupted?.invoke() }, handler)
          .build()

  private val focus =
      object : Voice.Focus {
        override fun request() =
            audio.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED

        override fun abandon() {
          audio.abandonAudioFocusRequest(focusRequest)
        }
      }

  private val noisy =
      object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
          if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) onInterrupted?.invoke()
        }
      }

  private val volume =
      object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
          onVolumeChange?.invoke()
        }
      }

  init {
    ContextCompat.registerReceiver(
        this.context,
        noisy,
        IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
        ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    // The volumes are system settings; this also fires for others, which changes nothing.
    this.context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, volume)
  }

  override fun close() {
    context.unregisterReceiver(noisy)
    context.contentResolver.unregisterContentObserver(volume)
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
    try {
      if (source.inAssets) {
        context.assets.openFd(source.path).use { extractor.setDataSource(it) }
      } else {
        extractor.setDataSource(source.path)
      }
      val track =
          (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/")
          } ?: return null
      val format = extractor.getTrackFormat(track)
      val durationMs = (format.getLong(MediaFormat.KEY_DURATION) / 1000).toInt()
      val heardMs = minOf(durationMs, trimAt?.let { (it * 1000).toInt() } ?: durationMs)
      if (maxOf(heardMs, lengthMs) > DECODED_UP_TO_MS) return stream(source, heardMs)
      extractor.selectTrack(track)
      return decode(extractor, format, trimAt)?.let {
        TrackVoice(it, lengthMs, attributes, focus, handler)
      }
    } finally {
      extractor.release()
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
