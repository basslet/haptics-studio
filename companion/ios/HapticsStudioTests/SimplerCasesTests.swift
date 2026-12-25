/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

struct SimplerCasesTests {
  @Test func simpler() throws {
    for kind in ["preset", "range", "shape", "ahap", "waveform"] {
      let cases = try Expected.data("Simpler")
      #expect(String(decoding: cases, as: UTF8.self).contains("\"\(kind)\""), "no \(kind) case")
    }
    // The keys differ with the kind, so each case is run as a file of its own.
    for object in try #require(
      JSONSerialization.jsonObject(with: Expected.data("Simpler")) as? [Expected.Object])
    {
      let data = try JSONSerialization.data(withJSONObject: [object])
      let failures = Expected.failures(
        "Simpler", in: data, inputs: inputs(object["kind"] as? String), run: run)
      for failure in failures {
        Issue.record(Comment(rawValue: failure))
      }
    }
  }

  private func inputs(_ kind: String?) -> Set<String> {
    switch kind {
    case "preset": ["kind", "phone", "column"]
    case "range": ["kind", "range", "end", "to"]
    default: ["kind", "settings", "input"]
    }
  }

  private func run(_ object: Expected.Object) throws -> Expected.Object {
    let kind: String = try Expected.value(object, "kind")
    switch kind {
    case "preset":
      let settings = Simpler.preset(
        try Expected.raw(object, "phone"), for: try Expected.raw(object, "column"))
      return ["settings": try Expected.encode(settings)]
    case "range":
      let range = try Expected.decode(
        try Expected.value(object, "range", as: [Any].self), as: FrequencyRange.self)
      let moved = Simpler.move(
        range, try Expected.raw(object, "end"), to: try Expected.value(object, "to"))
      return ["output": try Expected.encode(moved)]
    default:
      return ["output": try simplified(kind, object)]
    }
  }

  private func simplified(_ kind: String, _ object: Expected.Object) throws -> Any {
    let settings = try Expected.decode(
      try Expected.value(object, "settings", as: Expected.Object.self), as: Settings.self)
    let input: Expected.Object = try Expected.value(object, "input")
    switch kind {
    case "shape":
      return json(Simpler.apply(settings, to: try readShape(object, "input")))
    case "ahap":
      return try Expected.encode(
        Simpler.apply(settings, to: try Expected.decode(input, as: Ahap.self)))
    case "waveform":
      return try Expected.encode(
        Simpler.apply(settings, to: try Expected.decode(input, as: Waveform.self)))
    default:
      throw Expected.Malformed(what: "unknown kind \(kind)")
    }
  }
}
