/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

/// The harness itself: each of these has to fail a case.
struct ExpectedTests {
  private func failures(_ json: String) -> [String] {
    Expected.failures("Dial", in: Data(json.utf8), inputs: ["gripDeg"]) {
      ["grip": try Expected.value($0, "gripDeg", as: Double.self)]
    }
  }

  private let good = #"{"unit": "Dial", "case": "c", "gripDeg": 1, "grip": 1.0009}"#

  @Test func aGoodCasePasses() {
    #expect(failures("[\(good)]").isEmpty)
  }

  @Test(arguments: [
    "", "[]", "{}",
    #"[{"unit": "Ring", "case": "c", "gripDeg": 1, "grip": 1}]"#,
    #"[{"unit": "Dial", "case": "c", "gripDeg": 1, "grip": 1, "more": 0}]"#,
    #"[{"unit": "Dial", "case": "c", "gripDeg": 1, "grip": 1, "more": null}]"#,
    #"[{"unit": "Dial", "case": "c", "gripDeg": 1}]"#,
    #"[{"unit": "Dial", "case": null, "gripDeg": 1, "grip": 1}]"#,
    #"[{"unit": "Dial", "case": "c", "gripDeg": 1, "grip": 1.002}]"#,
    #"[{"unit": "Dial", "case": "c", "gripDeg": 1, "grip": true}]"#,
  ])
  func fails(_ json: String) {
    #expect(!failures(json).isEmpty)
  }

  @Test func anInputWithAnUnknownFieldFails() {
    for more: Any in [1, NSNull()] {
      let json: [String: Any] = [
        "method": NSNull(), "fixedStrength": false, "fixedFrequency": false, "emphasis": true,
        "range": [0, 100], "more": more,
      ]
      #expect(throws: (any Error).self) { try Expected.decode(json, as: Settings.self) }
    }
  }

  @Test func everyExpectedFileHasItsTest() throws {
    let folder = try #require(
      Bundle(for: BundleToken.self).url(forResource: "expected", withExtension: nil))
    let files = try FileManager.default.contentsOfDirectory(atPath: folder.path)
    #expect(
      Set(files) == [
        "Age.json", "Ahap.json", "Dial.json", "Length.json", "PlayLogic.json",
        "Ring.json", "Shape.json", "Simpler.json", "Vibration.json",
      ])
  }
}

private final class BundleToken {}
