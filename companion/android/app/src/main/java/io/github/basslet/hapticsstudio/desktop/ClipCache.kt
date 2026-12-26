/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.playback.readsAsSound
import java.io.File
import java.io.IOException
import java.util.UUID

private const val BLOCK = 1 shl 16

/**
 * The sounds of the desktop's project, in [folder] and nowhere else. No file is ever rewritten: a
 * changed sound is a new file, so a running play ends as it began.
 */
class ClipCache(
    private val folder: File,
    private val limit: Long = Limits.CACHED_SOUNDS,
    private val isSound: (File) -> Boolean = ::readsAsSound,
) {
  private val sizes = mutableMapOf<File, Long>()

  /** What an earlier run left belongs to no project. */
  init {
    clear()
  }

  /** [current] when it already holds these bytes; `null` when they cannot be kept or read. */
  fun store(bytes: ByteArray, current: File?): File? {
    if (current != null && holds(current, bytes)) return current
    val held = sizes.values.sum() - (sizes[current] ?: 0)
    if (held + bytes.size > limit) return null
    // The name is ours: nothing the desktop sends becomes part of a path.
    val file = File(folder, UUID.randomUUID().toString())
    val beside = File(folder, "${file.name}.part")
    try {
      folder.mkdirs()
      // shortcut: written on the main thread, 0.1 to 0.3 s for 115 MB in an emulator; move it off
      // when a long sound makes a screen stutter.
      beside.writeBytes(bytes)
      // Looked at before it replaces one that works.
      if (!isSound(beside) || !beside.renameTo(file)) throw IOException("not kept")
    } catch (e: IOException) {
      beside.delete()
      return null
    }
    sizes[file] = bytes.size.toLong()
    return file
  }

  fun remove(file: File) {
    sizes.remove(file)
    file.delete()
  }

  fun clear() {
    sizes.clear()
    folder.deleteRecursively()
  }

  private fun holds(file: File, bytes: ByteArray): Boolean {
    if (sizes[file] != bytes.size.toLong()) return false
    return try {
      file.inputStream().use { input ->
        val block = ByteArray(BLOCK)
        var at = 0
        while (at < bytes.size) {
          val count = input.read(block)
          if (count <= 0 || at + count > bytes.size) break
          if (!block.copyOf(count).contentEquals(bytes.copyOfRange(at, at + count))) break
          at += count
        }
        at == bytes.size
      }
    } catch (e: IOException) {
      false
    }
  }
}
