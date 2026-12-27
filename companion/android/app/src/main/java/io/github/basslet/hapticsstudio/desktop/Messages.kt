/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.model.AndroidWaveform
import io.github.basslet.hapticsstudio.model.Clip
import io.github.basslet.hapticsstudio.model.ClipGroup
import io.github.basslet.hapticsstudio.model.Project
import io.github.basslet.hapticsstudio.units.Shape
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * A clip as `get_clip` and `clip_update` carry it; [trimAt] is in seconds. [soundVersion] changes
 * with the sound file; an older desktop and a clip without a file name none.
 */
data class ClipData(
    val shape: Shape,
    val trimAt: Double?,
    val lastUpdate: Long,
    val hasSound: Boolean,
    val soundVersion: String?,
)

/** One message of the desktop, checked. See "Data Over the Wire" in `companion/README.md`. */
sealed interface Message {
  data object AuthRequired : Message

  data object AuthGranted : Message

  data class AuthResult(val ok: Boolean) : Message

  /** The clips are in the order of the list, and every one is in one group. */
  data class ProjectArrived(
      val project: Project,
      val isOlder: Boolean,
      /** What the computer calls itself; `null` where the desktop does not say. */
      val computerName: String?,
  ) : Message

  /** The reply to `get_clip`; no data for a clip without haptics. */
  data class ClipReply(val id: String, val data: ClipData?) : Message

  data class ClipUpdate(val id: String, val data: ClipData?) : Message

  /** No waveform when the desktop could not render the clip or it has no haptics. */
  data class Rendering(val id: String, val waveform: AndroidWaveform?, val plain: Boolean) :
      Message

  /** No envelope for a clip without haptics. */
  data class Envelope(val id: String, val envelope: AndroidPwle?) : Message

  data class SoundReply(val id: String, val bytes: ByteArray?) : Message

  data class CurrentClip(val id: String) : Message

  data object ProjectClose : Message

  data object TestPattern : Message

  companion object {
    private const val MAX_MS = 3_600_000L

    /** `null` for what is damaged or means nothing here: it counts as never having come. */
    fun read(event: String, payload: Any?): Message? {
      val fields = payload as? JSONObject ?: JSONObject()
      return when (event) {
        "auth_required" -> AuthRequired
        "auth_granted" -> AuthGranted
        "auth_request" -> AuthResult(fields.opt("status") == "ok")
        "current_project" -> project(fields)
        "project_close" -> ProjectClose
        "play_test_pattern" -> TestPattern
        "current_clip" -> text(fields.opt("currentClipId"))?.let(::CurrentClip)
        else -> text(fields.opt("clipId"))?.let { clipMessage(event, it, fields) }
      }
    }

    private fun clipMessage(event: String, id: String, fields: JSONObject): Message? =
        when (event) {
          "get_clip",
          "clip_update" -> {
            val data = if (fields.opt("haptic") == JSONObject.NULL) null else clipData(fields)
            when {
              data == null && fields.opt("haptic") != JSONObject.NULL -> null
              event == "get_clip" -> ClipReply(id, data)
              else -> ClipUpdate(id, data)
            }
          }
          "get_android" -> {
            val plain = fields.opt("emphasis") == false
            if (fields.opt("data") == JSONObject.NULL) Rendering(id, null, plain)
            else waveform(fields.opt("data"))?.let { Rendering(id, it, plain) }
          }
          "get_android_pwle" ->
              if (fields.opt("data") == JSONObject.NULL) Envelope(id, null)
              else envelope(fields.opt("data"))?.let { Envelope(id, it) }
          "get_audio_binary" -> {
            val bytes = fields.opt("audio") as? ByteArray
            if (bytes == null && fields.opt("audio") != JSONObject.NULL) null
            else SoundReply(id, bytes)
          }
          else -> null
        }

    private fun text(value: Any?): String? =
        (value as? String)?.takeIf { it.isNotEmpty() && it.length <= Limits.TEXT }

    private fun number(value: Any?): Double? =
        (value as? Number)?.toDouble()?.takeIf { it.isFinite() }

    private fun clipData(fields: JSONObject): ClipData? {
      val json = (fields.opt("haptic") as? String)?.takeIf { it.length <= Limits.HAPTIC }
      if (json == null) return null
      val trimAt = number(fields.opt("trimAt"))?.takeIf { it > 0 }
      val shape =
          try {
            Shape.from(JSONObject(json), trimAt ?: 0.0)
          } catch (e: JSONException) {
            return null
          } catch (e: StackOverflowError) {
            // The parser calls itself for every bracket.
            return null
          }
      val audio = fields.opt("audio") as? JSONObject
      return ClipData(
          shape,
          trimAt,
          number(fields.opt("lastUpdate"))?.toLong() ?: 0,
          hasSound = audio?.opt("exists") != false,
          soundVersion = text(audio?.opt("version")),
      )
    }

    /** Whole amplitudes from 0 to 255 and whole timings that add up to no more than an hour. */
    private fun waveform(value: Any?): AndroidWaveform? {
      val data = value as? JSONObject ?: return null
      val amplitudes = data.opt("amplitudes") as? JSONArray ?: return null
      val timings = data.opt("timings") as? JSONArray ?: return null
      val count = amplitudes.length()
      if (count == 0 || count != timings.length() || count > Limits.STEPS) return null
      val strengths = IntArray(count)
      val times = LongArray(count)
      var sum = 0L
      for (i in 0 until count) {
        strengths[i] = whole(amplitudes.opt(i), 255)?.toInt() ?: return null
        times[i] = whole(timings.opt(i), MAX_MS) ?: return null
        sum += times[i]
      }
      return if (sum > MAX_MS) null else AndroidWaveform(strengths, times)
    }

    /** Strengths and frequencies from 0 to 1 and whole durations of no more than an hour. */
    private fun envelope(value: Any?): AndroidPwle? {
      val points = (value as? JSONObject)?.opt("control_points") as? JSONArray ?: return null
      val count = points.length()
      if (count == 0 || count > Limits.STEPS) return null
      val strengths = FloatArray(count)
      val tones = FloatArray(count)
      val times = LongArray(count)
      var sum = 0L
      for (i in 0 until count) {
        val point = points.opt(i) as? JSONObject ?: return null
        strengths[i] = unit(point.opt("amplitude")) ?: return null
        tones[i] = unit(point.opt("frequency")) ?: return null
        times[i] = whole(point.opt("duration_ms"), MAX_MS) ?: return null
        sum += times[i]
      }
      return if (sum > MAX_MS) null else AndroidPwle(strengths, tones, times)
    }

    private fun unit(value: Any?): Float? = number(value)?.takeIf { it in 0.0..1.0 }?.toFloat()

    private fun whole(value: Any?, max: Long): Long? =
        number(value)?.takeIf { it >= 0 && it <= max && it % 1.0 == 0.0 }?.toLong()

    private fun objects(value: Any?): Sequence<JSONObject> {
      val array = value as? JSONArray ?: return emptySequence()
      return (0 until array.length()).asSequence().mapNotNull { array.opt(it) as? JSONObject }
    }

    private fun project(fields: JSONObject): Message? {
      if (fields.opt("clips") !is JSONArray) return null
      val entries = LinkedHashMap<String, Clip>()
      for (clip in objects(fields.opt("clips"))) {
        if (entries.size >= Limits.CLIPS) break
        val id = text(clip.opt("clipId")) ?: continue
        val lastUpdate = number(clip.opt("lastUpdate"))?.toLong() ?: 0
        entries.getOrPut(id) {
          Clip(id, text(clip.opt("name")) ?: "", text(clip.opt("mime")) ?: "", lastUpdate)
        }
      }
      val groups = groups(fields.opt("groups"), entries.keys)
      val project =
          Project(
              id = text(fields.opt("id")) ?: "",
              name = text(fields.opt("name")) ?: "",
              currentClipId = text(fields.opt("currentClipId")) ?: "",
              clips = groups.flatMap { it.clips }.mapNotNull { entries[it] },
              groups = groups,
              lastUpdate = number(fields.opt("lastUpdate"))?.toLong() ?: 0,
          )
      val isOlder = (number(fields.opt("protocol")) ?: 0.0) < 2
      return ProjectArrived(project, isOlder, text(fields.opt("hostname")))
    }

    /** Every clip in one group, once; a clip no group names stands alone at the end. */
    private fun groups(value: Any?, ids: Set<String>): List<ClipGroup> {
      val left = LinkedHashSet(ids)
      val groups = mutableListOf<ClipGroup>()
      for (group in objects(value).take(Limits.CLIPS)) {
        val named = group.opt("clips") as? JSONArray ?: continue
        val clips =
            (0 until named.length()).mapNotNull { i ->
              (named.opt(i) as? String)?.takeIf(left::remove)
            }
        if (clips.isEmpty()) continue
        val isFolder = group.opt("isFolder") == true
        val name = if (isFolder) text(group.opt("name")) else null
        groups.add(ClipGroup(text(group.opt("id")) ?: clips.first(), name, isFolder, clips))
      }
      return groups + left.map { ClipGroup(it, null, false, listOf(it)) }
    }
  }
}
