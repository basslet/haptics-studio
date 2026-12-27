/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio

import org.junit.Assert.assertEquals
import org.junit.Test

class HapticBenchTest {
  @Test
  fun sharpnessIsLinearOverTheUsableRange() {
    assertEquals(50f, sharpnessHz(0f, 50f, 164f), 0.001f)
    assertEquals(117.26f, sharpnessHz(0.59f, 50f, 164f), 0.001f)
    assertEquals(164f, sharpnessHz(1f, 50f, 164f), 0f)
    assertEquals(164f, sharpnessHz(1.1f, 50f, 164f), 0f)
  }
}
