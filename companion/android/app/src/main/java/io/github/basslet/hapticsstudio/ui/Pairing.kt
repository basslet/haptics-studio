/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.desktop.ConnectionState
import io.github.basslet.hapticsstudio.desktop.Desktop
import io.github.basslet.hapticsstudio.desktop.Timing
import io.github.basslet.hapticsstudio.model.Project
import io.github.basslet.hapticsstudio.playback.RenderedClip
import io.github.basslet.hapticsstudio.units.Shape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach

/**
 * The one [Desktop] of the app, joined to Play: hands it the project and its clips, tells the
 * desktop what was picked, and says how the connection changed. [Desktop] holds the rules. To be
 * used on the main thread.
 */
class Pairing(
    private val desktop: Desktop,
    private val model: PlayModel,
    private val wait: (Int, () -> Unit) -> Unit,
    private val announce: (Said) -> Unit,
) {
  val connect = ConnectModel(desktop, wait)
  private val demos = model.sections

  /** Counts the losses, so that the timer of an earlier one does nothing. */
  private var losses = 0
  private var isLost = false
  private var isLostForLong = false
  /** What was last said about the connection, and whether "no project" was said. */
  private var said: Said? = null
  private var saidNoProject = false

  init {
    model.desk = Desk(isPaired = desktop.paired.value != null)
    desktop.onCodeRefused = { announce(Said.CodeRefused) }
    // While a lesson or the test tap has the player, an edit waits: Play takes it when it is back.
    desktop.project.onClip = { if (model.staged.isEmpty()) model.player.update(it) }
    model.onPick = desktop::pick
    model.onWayIn = { opened -> if (opened) connect.begin() else connect.close() }
  }

  /**
   * Brings Play up to date after every change. [post] runs it once all of a change is made, not in
   * the middle of it.
   */
  fun watch(scope: CoroutineScope, post: (() -> Unit) -> Unit) {
    var due = false
    with(desktop.project) { merge(desktop.state, desktop.paired, project, clips, openId, lastChange, failed, hasNoProject) }
        .onEach {
          if (due) return@onEach
          due = true
          post {
            due = false
            show()
          }
        }
        .launchIn(scope)
  }

  fun show() {
    val state = desktop.state.value
    time(state)
    showClips()
    val project = desktop.project.project.value
    val isPaired = desktop.paired.value != null
    val computer = (state as? ConnectionState.About)?.computer
    val note = note(state, isPaired, project)
    model.desk =
        Desk(
            computer = computer?.name?.takeIf { isPaired && state !is ConnectionState.Disconnected },
            isLive = state.isConnected,
            isPaired = isPaired,
            note = note,
            states = project?.clips?.associate { it.clipId to desktop.project.loading(it.clipId) }.orEmpty(),
            isRetrying = isLost && !isLostForLong,
            change = desktop.project.lastChange.value,
            isEmptyProject = project?.clips?.isEmpty() == true)
    say(state, note)
    // The way in has done its work.
    if (model.panel == Panel.PAIR && state.isConnected) {
      model.panel = null
      model.tab = Tab.PLAY
    }
  }

  private fun time(state: ConnectionState) {
    if (state !is ConnectionState.Lost) {
      if (isLost) losses++
      isLost = false
      isLostForLong = false
      return
    }
    if (isLost) return
    isLost = true
    val loss = ++losses
    wait(Timing.LOST_NOTE_MS) {
      if (loss == losses) {
        isLostForLong = true
        show()
      }
    }
  }

  private fun note(state: ConnectionState, isPaired: Boolean, project: Project?): Desk.Note? =
      when (state) {
        ConnectionState.Idle,
        is ConnectionState.Looking,
        is ConnectionState.Connecting,
        is ConnectionState.Unreachable,
        is ConnectionState.Disconnected -> null
        is ConnectionState.CodeAsked,
        is ConnectionState.CodeWrong -> Desk.Note.CODE.takeIf { isPaired }
        is ConnectionState.Connected -> Desk.Note.NO_PROJECT.takeIf { hasNoProject }
        is ConnectionState.Older -> if (hasNoProject) Desk.Note.NO_PROJECT else Desk.Note.OLDER
        is ConnectionState.Refused -> Desk.Note.REFUSED.takeIf { isPaired }
        is ConnectionState.Lost ->
            if (!isLostForLong) null
            // Without clips of the project there is none to play.
            else if (project?.clips.isNullOrEmpty()) Desk.Note.UNREACHED else Desk.Note.LOST
      }

  private val hasNoProject
    get() = desktop.project.hasNoProject.value

  private fun showClips() {
    val project = desktop.project.project.value
    if (project == null) {
      if (model.project != null) model.show(demos, model.clip?.id)
      return
    }
    val clips = desktop.project.clips.value
    val names = project.clips.associate { it.clipId to it.name }
    val sections =
        project.groups.map { group ->
          ClipSection(
              group.name.takeIf { group.isFolder },
              // One that is still on its way is listed, with nothing to play.
              group.clips.mapNotNull { id -> names[id]?.let { clips[id] ?: onItsWay(id, it) } })
        }
    val open = desktop.project.openId.value ?: model.clip?.id
    if (sections != model.sections ||
        project.name != model.project ||
        (open != model.clip?.id && open in names)) {
      model.show(sections, open, project.name)
    }
  }

  private fun onItsWay(id: String, name: String) =
      RenderedClip(id, name, Shape(0, emptyList(), emptyList(), emptyList()), null, null, null)

  /** A change of the connection is said once, a short loss not at all. */
  private fun say(state: ConnectionState, note: Desk.Note?) {
    val next =
        when (state) {
          is ConnectionState.Connected -> Said.Connected(state.computer.name)
          is ConnectionState.Older -> Said.Connected(state.computer.name)
          is ConnectionState.Disconnected -> Said.Disconnected.takeIf { said != null }
          // What the line on Play says about a connection that is gone.
          ConnectionState.Idle,
          is ConnectionState.Looking,
          is ConnectionState.Connecting,
          is ConnectionState.CodeAsked,
          is ConnectionState.CodeWrong,
          is ConnectionState.Lost,
          is ConnectionState.Refused,
          is ConnectionState.Unreachable -> note?.let(Said::Note)
        }
    if (next != null && next != said) {
      said = next.takeIf { it != Said.Disconnected }
      saidNoProject = false
      announce(next)
    }
    // Beside the connection: a desktop without a project.
    if (desktop.project.project.value != null) saidNoProject = false
    if (note == Desk.Note.NO_PROJECT && !saidNoProject) {
      saidNoProject = true
      announce(Said.Note(note))
    }
  }
}
