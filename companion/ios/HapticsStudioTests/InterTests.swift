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
  private func width(_ text: String, _ weight: Inter.Weight, _ type: DynamicTypeSize = .large)
    -> CGFloat
  {
    let font = Inter.uiFont(17, weight, .body, type)
    #expect(font.familyName == "Inter")
    return (text as NSString).size(withAttributes: [.font: font]).width
  }

  @Test func theWeightsAreThoseOfTheVariableFont() {
    #expect(width("Demos", .semibold) > width("Demos", .medium))
    #expect(width("Demos", .medium) > width("Demos", .regular))
  }

  @Test func figuresAreTabular() {
    #expect(width("1111", .regular) == width("8888", .regular))
  }

  @Test func theSizeFollowsTheSystems() {
    #expect(width("Demos", .regular, .accessibility5) > 2 * width("Demos", .regular))
  }
}
