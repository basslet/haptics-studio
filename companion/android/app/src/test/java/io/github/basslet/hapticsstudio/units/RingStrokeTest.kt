/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import org.junit.Assert.assertNotNull
import org.junit.Test

class RingStrokeTest {
  /** The case files round to six decimals, so they cannot hold the threshold itself. */
  @Test
  fun theThresholdItselfIsNotSilent() {
    val points = listOf(Point(0.0, Constants.silentBelow), Point(50.0, Constants.silentBelow))
    assertNotNull(Ring(Shape(50, points, emptyList(), emptyList()), Mode.ONESHOT).stroke(0, 1))
  }
}
