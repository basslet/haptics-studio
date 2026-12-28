// SPDX-License-Identifier: MIT

package io.github.basslet.hapticsstudio.desktop

/** A desktop made up for a test of the screens; only a debug build has one. */
internal interface MadeUpDesktop : Finder {
  val computer: Computer
  val isPaired: Boolean
  val isRefused: Boolean

  fun link(): Link
}
