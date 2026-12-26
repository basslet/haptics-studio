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
  private var said: Said? = null

  init {
    model.desk = Desk(isPaired = desktop.paired.value != null)
    desktop.project.onClip = model.player::update
    model.onPick = desktop::pick
    model.onWayIn = { opened -> if (opened) connect.begin() else connect.close() }
  }

  /**
   * Brings Play up to date after every change. [post] runs it once all of a change is made, not in
   * the middle of it.
   */
  fun watch(scope: CoroutineScope, post: (() -> Unit) -> Unit) {
    var due = false
    with(desktop.project) { merge(desktop.state, desktop.paired, project, clips, openId, lastChange, failed) }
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
    model.desk =
        Desk(
            computer = computer?.name?.takeIf { isPaired && state !is ConnectionState.Disconnected },
            isLive = state.isConnected,
            isPaired = isPaired,
            note = note(state, isPaired, project),
            states = project?.clips?.associate { it.clipId to desktop.project.loading(it.clipId) }.orEmpty(),
            isRetrying = isLost && !isLostForLong,
            change = desktop.project.lastChange.value,
            isEmptyProject = project?.clips?.isEmpty() == true)
    say(state)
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
        is ConnectionState.Connected,
        is ConnectionState.Unreachable,
        is ConnectionState.Disconnected -> null
        is ConnectionState.CodeAsked,
        is ConnectionState.CodeWrong -> Desk.Note.CODE.takeIf { isPaired }
        is ConnectionState.Older -> Desk.Note.OLDER
        is ConnectionState.Refused -> Desk.Note.REFUSED.takeIf { isPaired }
        is ConnectionState.Lost ->
            if (!isLostForLong) null
            else if (project == null) Desk.Note.UNREACHED else Desk.Note.LOST
      }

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
  private fun say(state: ConnectionState) {
    val next =
        when (state) {
          is ConnectionState.Connected -> Said.Connected(state.computer.name)
          is ConnectionState.Older -> Said.Connected(state.computer.name)
          is ConnectionState.Lost -> Said.Lost.takeIf { isLostForLong } ?: return
          is ConnectionState.Disconnected -> Said.Disconnected.takeIf { said != null } ?: return
          ConnectionState.Idle,
          is ConnectionState.Looking,
          is ConnectionState.Connecting,
          is ConnectionState.CodeAsked,
          is ConnectionState.CodeWrong,
          is ConnectionState.Refused,
          is ConnectionState.Unreachable -> return
        }
    if (next == said) return
    said = next.takeIf { it != Said.Disconnected }
    announce(next)
  }
}
