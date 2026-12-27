/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RingStrokeTest {
  /** A clip of 72 ms in Loop has a bar for each ms; bar 3 and 4 are loud. */
  private fun ring(quiet: Double): Ring {
    val points =
        listOf(0.0 to quiet, 3.0 to quiet, 3.0 to 0.5, 5.0 to 0.5, 5.0 to quiet, 72.0 to quiet)
            .map { Point(it.first, it.second) }
    return Ring(Shape(72, points, emptyList(), emptyList()), Mode.LOOP)
  }

  @Test
  fun aBarBelowTheThresholdIsTheGreyDot() {
    assertNull(ring(0.0).stroke(0, 1))
    assertNull(ring(0.0002).stroke(0, 1))
    assertNull(ring(0.0039).stroke(10, 1))
    assertNotNull(ring(Constants.silentBelow).stroke(10, 1))
  }

  @Test
  fun aStrokeForTwoBarsIsSilentOnlyIfBothAre() {
    assertNull(ring(0.0).stroke(0, 2))
    // Bars 2 to 5 touch the loud part; 1 and 6 do not.
    assertEquals(0.5, ring(0.0).stroke(1, 2)!!.height, 1e-9)
    assertEquals(0.5, ring(0.0).stroke(5, 2)!!.height, 1e-9)
    assertNull(ring(0.0).stroke(6, 2))
  }
}
