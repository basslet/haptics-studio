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
import io.github.basslet.hapticsstudio.playback.PlayableClip
import io.github.basslet.hapticsstudio.units.Constants
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Phone
import io.github.basslet.hapticsstudio.units.PlayLogic
import io.github.basslet.hapticsstudio.units.Ring
import io.github.basslet.hapticsstudio.units.Settings
import io.github.basslet.hapticsstudio.units.Shape
import io.github.basslet.hapticsstudio.units.Simpler

enum class Tab { PLAY, LEARN, SETTINGS }

enum class Panel { CLIPS, SIMPLER, CONNECT, PAIR }

/**
 * Which button plays: the ring on Play, one of the two in the simpler phone's panel, or one of a
 * lesson, the test tap or the first screen.
 */
enum class Trigger { PLAY, DESIGNED, SIMPLER, LESSON }

/** A group of the clip list; the demos are one without a title. */
data class ClipSection(val title: String?, val clips: List<PlayableClip>)

/** The ring of a play that started, also for a moment after it ended. */
data class Lit(val on: Trigger, val startedAt: Long, val clip: PlayableClip)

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
      restage()
    }

  private var panelState by mutableStateOf<Panel?>(null)
  var panel: Panel?
    get() = panelState
    set(value) {
      if (value == panelState) return
      leave()
      val before = panelState
      panelState = value
      if (before == Panel.PAIR || value == Panel.PAIR) onWayIn?.invoke(value == Panel.PAIR)
    }

  /** For how long a screen of Learn or Settings takes no tap after it arrived; see `Stage.kt`. */
  var doubleTapMs = 300L
  internal var arrivedAt: Long? = null
  internal var touchedAt: Long? = null

  private var learnPathState by mutableStateOf(emptyList<LearnRoute>())

  /** The screens over the cards of Learn. */
  var learnPath: List<LearnRoute>
    get() = learnPathState
    set(value) {
      learnPathState = value
      restage()
    }

  private var settingsPathState by mutableStateOf(emptyList<SettingsRoute>())

  /** The screens over the rows of Settings. */
  var settingsPath: List<SettingsRoute>
    get() = settingsPathState
    set(value) {
      settingsPathState = value
      restage()
    }

  private var atStartState by mutableStateOf(false)

  /** The first screen shows. */
  var isAtStart: Boolean
    get() = atStartState
    set(value) {
      atStartState = value
      restage()
    }

  /** The demos and lesson clips the app carries, whatever Play has. */
  var library: List<PlayableClip> = emptyList()

  /** The clips of the screen that shows, in place of Play's; see `Stage.kt`. */
  internal var staged: List<PlayableClip> = emptyList()

  /** The one of [staged] whose button was pressed last. */
  var stagedId by mutableStateOf<String?>(null)
    internal set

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

  /** Whether the phone plays envelopes, which have a frequency. */
  var hasFrequency by mutableStateOf(player.hasFrequency)
    internal set

  /** Debug builds may say what This phone shows, for a picture. */
  internal var madeUpReport: PhoneReport? = null

  /** Debug builds may say what the volume is, for a picture. */
  var forcedVolumeZero by mutableStateOf<Boolean?>(null)
    internal set

  var desk by mutableStateOf(Desk())
  var project by mutableStateOf<String?>(null)
    private set

  /** A clip of the project was picked here. */
  var onPick: ((String) -> Unit)? = null

  /** The way to a computer was opened, or left. */
  var onWayIn: ((Boolean) -> Unit)? = null

  /** The panel for a paired phone, else the way in. */
  fun openConnection() {
    panel = if (desk.isPaired) Panel.CONNECT else Panel.PAIR
  }

  /** How often a ring was drawn and Play composed, so that a test sees what redraws. */
  internal var ringDraws = 0
  internal var playCompositions = 0

  internal val logics = mutableMapOf<Trigger, PlayLogic>()
  internal var lastHitAt: Long? = null

  /** The clip of the last start, as it was then. */
  internal var started: PlayableClip? = null

  /** Counts the starts, so that the end of an earlier one does not darken the ring. */
  internal var starts = 0

  val clips: List<PlayableClip>
    get() = sections.flatMap { it.clips }

  val clip: PlayableClip?
    get() = clips.find { it.id == openId }

  init {
    player.simpler = phones.active
    player.onStarted = { playing?.let { on -> started?.let { lit = Lit(on, now(), it) } } }
    player.onEnded = ::ended
    player.onCut = ::leave
    ready()
  }

  /** Other clips, or the same ones after an edit; [project] is their project, `null` for the demos. */
  fun show(sections: List<ClipSection>, open: String?, project: String? = null) {
    val there = sections.flatMap { it.clips }
    // A clip that is gone from the list is none.
    val id = there.find { it.id == open }?.id ?: there.firstOrNull()?.id
    if (id != openId) leavePlay()
    this.sections = sections
    this.project = project
    if (id != openId) select(id) else ready()
  }

  fun open(id: String) {
    if (clips.none { it.id == id }) return
    if (id != openId) {
      leavePlay()
      select(id)
    }
    // Also for the clip that is shown: the desktop may have none open.
    if (project != null) onPick?.invoke(id)
  }

  /** The next clip, or the previous one; the list wraps around. */
  fun step(by: Int) {
    val ids = clips.map { it.id }
    val index = ids.indexOf(openId)
    if (index >= 0) open(ids[(index + by).mod(ids.size)])
  }

  private fun select(id: String?) {
    openId = id
    logics.keys.removeAll { it != Trigger.LESSON }
    gapMs = null
    ready()
  }

  /** Hands what shows, or the open clip and its neighbours, to the player ahead of a press. */
  internal fun ready() {
    staged.find { it.id == stagedId }?.let { return player.open(it, staged) }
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
  fun shape(clip: PlayableClip, on: Trigger): Shape {
    val settings = phones.active
    return if (on == Trigger.DESIGNED || on == Trigger.LESSON || settings == null) clip.shape
    else Simpler.shape(clip.shape, settings)
  }

  fun ring(on: Trigger, clip: PlayableClip? = shownClip(on)): Ring {
    val empty = Shape(0, emptyList(), emptyList(), emptyList())
    return Ring(clip?.let { shape(it, on) } ?: empty, modeOf(on))
  }

  /** While its ring is lit, a play shows the clip it started with, also after an edit. */
  fun shownClip(on: Trigger): PlayableClip? = lit?.takeIf { it.on == on }?.clip ?: clipOf(on)

  /** The panel's buttons have no ring to drag: in Scroll they play once. */
  fun modeOf(on: Trigger) =
      when {
        // A lesson and the test tap play once, whatever Play is set to.
        on == Trigger.LESSON -> Mode.ONESHOT
        on != Trigger.PLAY && mode == Mode.SCROLL -> Mode.ONESHOT
        else -> mode
      }

  /** How long the last bars stay lit after [lit]'s play has ended. */
  internal fun litLeftMs(): Long {
    val shown = lit ?: return 0
    return shown.clip.shape.lengthMs + Constants.minLitMs - (now() - shown.startedAt)
  }
}
