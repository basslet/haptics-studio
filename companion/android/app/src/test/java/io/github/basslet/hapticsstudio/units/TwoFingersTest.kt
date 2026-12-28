/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The second finger never starts, restarts or keeps a play running. */
class TwoFingersTest {
  private val second =
      listOf(PlayEvent.Press(2), PlayEvent.Turn(90.0, 2), PlayEvent.Release(2), PlayEvent.Cancel(2))

  @Test
  fun whileTheFirstIsDownTheSecondDoesNothing() {
    for (mode in Mode.entries) {
      for (lengthMs in listOf(50, 30000)) {
        val logic = PlayLogic(mode, lengthMs)
        logic.on(PlayEvent.Press(1), 0)
        for (event in second) assertNull("$mode $lengthMs $event", logic.on(event, 100))
      }
    }
  }

  @Test
  fun leftAloneTheSecondStillDoesNothing() {
    for (mode in Mode.entries) {
      for (lengthMs in listOf(50, 30000)) {
        val logic = PlayLogic(mode, lengthMs)
        logic.on(PlayEvent.Press(1), 0)
        logic.on(PlayEvent.Press(2), 10)
        val stops = mode == Mode.HOLD || mode == Mode.LOOP
        val released = logic.on(PlayEvent.Release(1), 20)
        assertEquals("$mode $lengthMs", if (stops) Command.STOP else null, released)
        for (event in second.drop(1)) assertNull("$mode $lengthMs $event", logic.on(event, 100))
      }
    }
  }
}
