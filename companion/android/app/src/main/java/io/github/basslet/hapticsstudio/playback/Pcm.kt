/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.ByteArrayOutputStream

private const val TIMEOUT_US = 10_000L

/** So many waits in a row without sound, 2 s, and a decoder is taken for stuck. */
private const val MAX_EMPTY = 200

/** A decoded sound. */
internal class Pcm(val data: ByteArray, val rate: Int, val channels: Int, val encoding: Int) {
  val frameBytes = channels * sampleBytes(encoding)
}

private fun sampleBytes(encoding: Int) =
    when (encoding) {
      AudioFormat.ENCODING_PCM_8BIT -> 1
      AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
      AudioFormat.ENCODING_PCM_32BIT,
      AudioFormat.ENCODING_PCM_FLOAT -> 4
      else -> 2
    }

/**
 * Decodes the selected track of [extractor], of the given [format], up to [endSeconds] and no
 * further; `null` for nothing to hear, or more channels than two.
 */
internal fun decode(extractor: MediaExtractor, format: MediaFormat, endSeconds: Double): Pcm? {
  val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
  try {
    codec.configure(format, null, null, 0)
    codec.start()
    val bytes = ByteArrayOutputStream()
    drain(codec, extractor, bytes, endSeconds)
    val out = Output(codec.outputFormat)
    if (out.channels > 2) return null
    val frames = minOf(bytes.size() / out.frameBytes, (endSeconds * out.rate).toInt())
    if (frames <= 0) return null
    val data = bytes.toByteArray().copyOf(frames * out.frameBytes)
    return Pcm(data, out.rate, out.channels, out.encoding)
  } finally {
    codec.release()
  }
}

/** What the decoder says it gives. */
private class Output(format: MediaFormat) {
  val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
  val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
  val encoding =
      if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
        format.getInteger(MediaFormat.KEY_PCM_ENCODING)
      } else {
        AudioFormat.ENCODING_PCM_16BIT
      }
  val frameBytes = channels * sampleBytes(encoding)
}

private fun drain(
    codec: MediaCodec,
    extractor: MediaExtractor,
    into: ByteArrayOutputStream,
    endSeconds: Double,
) {
  val info = MediaCodec.BufferInfo()
  var fed = false
  var empty = 0
  while (true) {
    if (!fed) fed = feed(codec, extractor)
    val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
    if (index < 0) {
      check(++empty < MAX_EMPTY) { "the decoder is stuck" }
      continue
    }
    empty = 0
    val buffer = codec.getOutputBuffer(index)!!
    val chunk = ByteArray(info.size)
    buffer.position(info.offset)
    buffer.get(chunk)
    into.write(chunk)
    codec.releaseOutputBuffer(index, false)
    val out = Output(codec.outputFormat)
    if (into.size() >= endSeconds * out.rate * out.frameBytes) return
    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
  }
}

/** Gives the decoder the next piece of the file; `true` once it has been told there is no more. */
private fun feed(codec: MediaCodec, extractor: MediaExtractor): Boolean {
  val index = codec.dequeueInputBuffer(TIMEOUT_US)
  if (index < 0) return false
  val size = extractor.readSampleData(codec.getInputBuffer(index)!!, 0)
  if (size < 0) {
    codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
    return true
  }
  codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
  extractor.advance()
  return false
}
