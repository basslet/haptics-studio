/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI
import Testing

@testable import HapticsStudio

struct InterTests {
  private func width(
    _ text: String, _ weight: Inter.Weight, _ type: DynamicTypeSize = .large, tabular: Bool = false
  ) -> CGFloat {
    let font = Inter.uiFont(17, weight, .body, type, tabular: tabular)
    #expect(font.familyName == "Inter")
    return (text as NSString).size(withAttributes: [.font: font]).width
  }

  @Test func theWeightsAreThoseOfTheVariableFont() {
    #expect(width("Demos", .semibold) > width("Demos", .medium))
    #expect(width("Demos", .medium) > width("Demos", .regular))
  }

  @Test func figuresAreTabularWhereAValueIsShown() {
    #expect(width("1111", .regular, tabular: true) == width("8888", .regular, tabular: true))
  }

  @Test func elsewhereTheHyphenKeepsItsWidth() {
    #expect(width("-", .regular) < width("-", .regular, tabular: true))
  }

  @Test(arguments: [RingStyle.large, .panel, .row])
  func theDotsStayInsideTheRingsDrawing(_ style: RingStyle) {
    // The farthest a full emphasis point reaches, with half of its lit dot.
    #expect(style.inner + style.stub + style.bar + style.gap + style.line * 1.2 <= 0.5)
  }

  @Test func theSizeFollowsTheSystems() {
    #expect(width("Demos", .regular, .accessibility5) > 2 * width("Demos", .regular))
  }
}
