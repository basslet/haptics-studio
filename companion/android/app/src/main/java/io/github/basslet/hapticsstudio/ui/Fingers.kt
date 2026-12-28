/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import kotlin.math.atan2

/** [angle] is seen from the middle, in degrees, clockwise from 3 o'clock. */
sealed interface Touched {
  data class Down(val finger: Int, val angle: Double) : Touched

  data class Move(val finger: Int, val angle: Double) : Touched

  data class Up(val finger: Int) : Touched

  data class Cancel(val finger: Int) : Touched
}

private fun angle(position: Offset, size: IntSize) =
    Math.toDegrees(
        atan2(position.y - size.height / 2.0, position.x - size.width / 2.0))

/**
 * Every finger on a shape, from touch down to its release or cancel. [inside] takes a distance from
 * the middle, as a part of the width. What it takes, nothing else gets: no scrolling starts from it.
 */
fun Modifier.fingers(inside: (Float) -> Boolean, on: () -> (Touched) -> Unit) =
    pointerInput(Unit) {
      val down = mutableMapOf<PointerId, Int>()
      var count = 0
      awaitPointerEventScope {
        try {
          while (true) {
            for (change in awaitPointerEvent(PointerEventPass.Main).changes) {
              val finger = down[change.id]
              if (finger == null) {
                val middle = Offset(size.width / 2f, size.height / 2f)
                val radius = (change.position - middle).getDistance() / size.width
                if (!change.changedToDown() || !inside(radius)) continue
                down[change.id] = ++count
                on()(Touched.Down(count, angle(change.position, size)))
              } else if (change.changedToUpIgnoreConsumed()) {
                down.remove(change.id)
                // The system's cancel arrives as a release that is consumed already.
                on()(if (change.isConsumed) Touched.Cancel(finger) else Touched.Up(finger))
              } else {
                on()(Touched.Move(finger, angle(change.position, size)))
              }
              change.consume()
            }
          }
        } finally {
          // The shape goes while a finger is on it: that finger has let go.
          for (finger in down.values) on()(Touched.Cancel(finger))
        }
      }
    }
