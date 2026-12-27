/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

struct DesignTests {
  private func contrast(_ a: RGB, _ b: RGB) -> Double {
    func luminance(_ colour: RGB) -> Double {
      let linear = [colour.red, colour.green, colour.blue].map { channel in
        channel <= 0.04045 ? channel / 12.92 : pow((channel + 0.055) / 1.055, 2.4)
      }
      return 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2]
    }
    let both = [luminance(a), luminance(b)].sorted()
    return (both[1] + 0.05) / (both[0] + 0.05)
  }

  @Test func theColoursOfTheDesign() {
    #expect(
      [Colors.low, Colors.high, Colors.emphasis, Colors.limit, Colors.ground, Colors.background]
        == [0x6178FD, 0xFF66BF, 0xA8BEFF, 0xFFBE00, 0x272727, 0x18191A].map { RGB($0) })
    #expect(Colors.hues.first == Colors.low && Colors.hues.last == Colors.high)
    #expect(Colors.hues.count == 6)
  }

  @Test func textHasAContrastOfAtLeast4Point5() {
    for ground in [Colors.background, Colors.card, Colors.chip, Colors.ground] {
      for text in [Colors.text, Colors.dimText, Colors.bodyText, Colors.touch, Colors.limit] {
        #expect(contrast(text, ground) >= 4.5, "\(text) on \(ground)")
      }
    }
    for ground in [Colors.touch, Colors.selected] {
      #expect(contrast(Colors.ink, ground) >= 4.5, "ink on \(ground)")
    }
  }

  @Test func theConstantsOfThePlan() {
    #expect(Constants.barCount == 72 && Constants.barsPerDot == 3)
    #expect(Constants.shortTurnMs == 1000 && Constants.minLitMs == 300)
    #expect(Constants.holdToStopMs == 400 && Constants.stoppableLengthMs == 1000)
    #expect(Constants.scrollStepsPerTurn == 12 && Constants.minHitGapMs == 50)
    #expect(Constants.swipeDistance == 40)
    #expect(Constants.minRangeWidthPercent == 10 && Constants.fullStrengthFrom == 0.02)
  }

  /// A clip of 72 ms in Loop has a bar for each ms; bars 2 to 5 touch the loud part.
  private func ring(_ quiet: Double) -> Ring {
    let points = [(0.0, quiet), (3, quiet), (3, 0.5), (5, 0.5), (5, quiet), (72, quiet)]
      .map { Shape.Point(ms: $0.0, value: $0.1) }
    return Ring(
      shape: Shape(lengthMs: 72, amplitude: points, frequency: [], emphasis: []), mode: .loop)
  }

  @Test func aBarBelowTheThresholdIsTheGreyDot() {
    #expect(ring(0).stroke(from: 0, group: 1) == nil)
    #expect(ring(0.0002).stroke(from: 0, group: 1) == nil)
    #expect(ring(0.0039).stroke(from: 10, group: 1) == nil)
    #expect(ring(Constants.silentBelow).stroke(from: 10, group: 1) != nil)
  }

  @Test func aStrokeForTwoBarsIsSilentOnlyIfBothAre() {
    #expect(ring(0).stroke(from: 0, group: 2) == nil)
    #expect(ring(0).stroke(from: 1, group: 2)?.height == 0.5)
    #expect(ring(0).stroke(from: 5, group: 2)?.height == 0.5)
    #expect(ring(0).stroke(from: 6, group: 2) == nil)
  }
}
