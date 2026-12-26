/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.basslet.hapticsstudio.playback.Player
import io.github.basslet.hapticsstudio.playback.RenderedClip
import io.github.basslet.hapticsstudio.units.Constants
import io.github.basslet.hapticsstudio.units.Length
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Phone
import io.github.basslet.hapticsstudio.units.PlayLogic
import io.github.basslet.hapticsstudio.units.Ring
import io.github.basslet.hapticsstudio.units.Settings
import io.github.basslet.hapticsstudio.units.Shape
import io.github.basslet.hapticsstudio.units.Simpler

enum class Tab { PLAY, LEARN, SETTINGS }

enum class Panel { CLIPS, SIMPLER, CONNECT }

/** Which button plays: the ring on Play, or one of the two in the simpler phone's panel. */
enum class Trigger { PLAY, DESIGNED, SIMPLER }

/** A group of the clip list; the demos are one without a title. */
data class ClipSection(val title: String?, val clips: List<RenderedClip>)

/** The ring of a play that started, also for a moment after it ended. */
data class Lit(val on: Trigger, val startedAt: Long, val clip: RenderedClip)

/**
 * What the screens show and do. The rules are in the units and in [Player]; this passes on what was
 * touched and says who leaves Play. `PlayEvents.kt` holds the playing. To be used on the main
 * thread.
 *
 * [now] is a clock in milliseconds, [wait] calls `then` after `ms`.
 */
class PlayModel(
    val player: Player,
    val phones: SimplerPhones,
    sections: List<ClipSection>,
    internal val now: () -> Long,
    internal val wait: (ms: Int, then: () -> Unit) -> Unit,
) {
  private var modeState by mutableStateOf(Mode.ONESHOT)
  var mode: Mode
    get() = modeState
    set(value) {
      if (value == modeState) return
      leave()
      modeState = value
      gapMs = null
    }

  private var tabState by mutableStateOf(Tab.PLAY)
  var tab: Tab
    get() = tabState
    set(value) {
      if (value == tabState) return
      leave()
      tabState = value
    }

  private var panelState by mutableStateOf<Panel?>(null)
  var panel: Panel?
    get() = panelState
    set(value) {
      if (value == panelState) return
      leave()
      panelState = value
    }

  var sections by mutableStateOf(sections)
    private set

  private var openId by mutableStateOf(sections.firstOrNull()?.clips?.firstOrNull()?.id)
  var playing by mutableStateOf<Trigger?>(null)
    internal set

  /** The button that a finger silenced and has not let go. */
  var halted by mutableStateOf<Trigger?>(null)
    internal set

  var lit by mutableStateOf<Lit?>(null)
    internal set

  var gripDeg by mutableStateOf(90.0)
    internal set

  var turned by mutableStateOf(false)
    internal set

  var gapMs by mutableStateOf<Int?>(null)
    internal set

  /** The elapsed time the ring shows instead of the clock's, for pictures. */
  var frozenMs: Long? = null
    internal set

  /** Debug builds may say otherwise, for a picture. */
  var hasHaptics by mutableStateOf(player.hasHaptics)
    internal set

  /** Debug builds may say what the volume is, for a picture. */
  var forcedVolumeZero by mutableStateOf<Boolean?>(null)
    internal set

  internal val logics = mutableMapOf<Trigger, PlayLogic>()
  internal var lastHitAt: Long? = null

  /** The clip of the last start, as it was then. */
  internal var started: RenderedClip? = null

  /** Counts the starts, so that the end of an earlier one does not darken the ring. */
  internal var starts = 0

  val clips: List<RenderedClip>
    get() = sections.flatMap { it.clips }

  val clip: RenderedClip?
    get() = clips.find { it.id == openId }

  init {
    player.simpler = phones.active
    player.onStarted = { playing?.let { on -> started?.let { lit = Lit(on, now(), it) } } }
    player.onEnded = ::ended
    player.onCut = ::leave
    ready()
  }

  /** Other clips, or the same ones after an edit. */
  fun show(sections: List<ClipSection>, open: String?) {
    val there = sections.flatMap { it.clips }
    // A clip that is gone from the list is none.
    val id = there.find { it.id == open }?.id ?: there.firstOrNull()?.id
    if (id != openId) leave()
    this.sections = sections
    if (id != openId) select(id) else ready()
  }

  fun open(id: String) {
    if (id == openId || clips.none { it.id == id }) return
    leave()
    select(id)
  }

  /** The next clip, or the previous one; the list wraps around. */
  fun step(by: Int) {
    val ids = clips.map { it.id }
    val index = ids.indexOf(openId)
    if (index >= 0) open(ids[(index + by).mod(ids.size)])
  }

  private fun select(id: String?) {
    openId = id
    logics.clear()
    gapMs = null
    ready()
  }

  /** Hands the open clip and its neighbours to the player, ahead of a press. */
  private fun ready() {
    val clips = clips
    val index = clips.indexOfFirst { it.id == openId }
    if (index < 0) return
    val near = listOf(1, -1).map { clips[(index + it).mod(clips.size)] }
    player.open(clips[index], near)
  }

  fun pick(phone: Phone?) {
    leave()
    phones.selected = phone
    apply()
  }

  /** Keeps the settings; [apply] hands them to the player once the person lets go. */
  fun change(settings: Settings, applying: Boolean = true) {
    phones.set(settings)
    if (applying) apply()
  }

  fun reset() {
    phones.reset()
    apply()
  }

  /** Ahead of the press: the player prepares its clips again. */
  fun apply() {
    if (player.simpler != phones.active) player.simpler = phones.active
  }

  /** The clip as it is drawn for a button: as it plays. */
  fun shape(clip: RenderedClip, on: Trigger): Shape {
    val settings = phones.active
    return if (on == Trigger.DESIGNED || settings == null) clip.shape
    else Simpler.shape(clip.shape, settings)
  }

  fun ring(on: Trigger, clip: RenderedClip? = shownClip(on)): Ring {
    val empty = Shape(0, emptyList(), emptyList(), emptyList())
    return Ring(clip?.let { shape(it, on) } ?: empty, modeOf(on))
  }

  /** While its ring is lit, a play shows the clip it started with, also after an edit. */
  fun shownClip(on: Trigger): RenderedClip? = lit?.takeIf { it.on == on }?.clip ?: clip

  /** The panel's buttons have no ring to drag: in Scroll they play once. */
  fun modeOf(on: Trigger) = if (on != Trigger.PLAY && mode == Mode.SCROLL) Mode.ONESHOT else mode

  /**
   * The length of the open clip, and what is missing of it; while it plays, the time within it, if
   * the line is [counting].
   */
  fun lengthLine(words: Words, hasSound: Boolean, volumeZero: Boolean, counting: Boolean = true): String {
    val lengthMs = shownClip(Trigger.PLAY)?.shape?.lengthMs ?: 0
    val counts = counting && mode != Mode.SCROLL && playing == Trigger.PLAY
    var elapsed = if (counts) elapsed(Trigger.PLAY) else null
    // A loop counts each turn anew.
    if (mode == Mode.LOOP && lengthMs > 0) elapsed = elapsed?.rem(lengthMs)
    val length = Length.of(lengthMs, elapsed).text(words)
    return when {
      lengthMs == 0 -> length
      !hasSound -> words.string(io.github.basslet.hapticsstudio.R.string.length_no_sound, length)
      forcedVolumeZero ?: volumeZero -> words.string(io.github.basslet.hapticsstudio.R.string.length_volume_off, length)
      else -> length
    }
  }

  /** How long the last bars stay lit after [lit]'s play has ended. */
  internal fun litLeftMs(): Long {
    val shown = lit ?: return 0
    return shown.clip.shape.lengthMs + Constants.minLitMs - (now() - shown.startedAt)
  }
}
