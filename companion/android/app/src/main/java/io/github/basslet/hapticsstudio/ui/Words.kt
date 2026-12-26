/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.content.res.Resources
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.desktop.AddressError
import io.github.basslet.hapticsstudio.desktop.ConnectionState

// The words of every state. Each `when` names all cases and is used as a value, so that a state
// added later does not compile without its words.

/** The line of the connection panel and of Settings. */
val ConnectionState.words: Int
  get() =
      when (this) {
        ConnectionState.Idle,
        is ConnectionState.Disconnected -> R.string.state_not_connected
        is ConnectionState.Looking -> R.string.state_looking
        is ConnectionState.Connecting -> R.string.state_connecting
        is ConnectionState.CodeAsked -> R.string.state_code_asked
        is ConnectionState.CodeWrong -> R.string.state_code_wrong
        is ConnectionState.Connected -> R.string.state_connected
        is ConnectionState.Older -> R.string.state_older
        is ConnectionState.Lost -> R.string.state_lost
        is ConnectionState.Refused -> R.string.state_refused
        is ConnectionState.Unreachable -> R.string.state_unreachable
      }

/** The same line, where a computer whose clips were never here was not lost. */
fun ConnectionState.words(hasProject: Boolean): Int =
    if (this is ConnectionState.Lost && !hasProject) R.string.state_unreachable else words

/** The line above the clip on Play. */
val Desk.Note.words: Int
  get() =
      when (this) {
        Desk.Note.LOST -> R.string.note_lost
        Desk.Note.UNREACHED -> R.string.note_unreached
        Desk.Note.REFUSED -> R.string.state_refused
        Desk.Note.CODE -> R.string.state_code_asked
        Desk.Note.OLDER -> R.string.note_older
        Desk.Note.NO_PROJECT -> R.string.note_no_project
      }

val ConnectModel.Problem.words: Int
  get() =
      when (this) {
        is ConnectModel.Problem.Typed ->
            when (error) {
              AddressError.EMPTY -> R.string.problem_empty
              AddressError.PORT -> R.string.problem_port
              AddressError.IPV4 -> R.string.problem_ipv4
              AddressError.FORM -> R.string.problem_form
            }
        ConnectModel.Problem.Unanswered -> R.string.problem_unanswered
      }

fun Said.words(resources: Resources): String =
    when (this) {
      is Said.Connected -> resources.getString(R.string.said_connected, computer)
      is Said.Note -> resources.getString(note.words)
      Said.CodeRefused -> resources.getString(R.string.code_wrong_again)
      Said.Disconnected -> resources.getString(R.string.said_disconnected)
    }
