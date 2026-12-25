/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

private final class TestBundle {}

/// Runs the cases of `companion/shared/expected/` strictly: what a test does not know fails it.
enum Expected {
  typealias Object = [String: Any]

  static func data(_ unit: String) throws -> Data {
    let url = Bundle(for: TestBundle.self)
      .url(forResource: unit, withExtension: "json", subdirectory: "expected")
    return try Data(contentsOf: try #require(url, "expected/\(unit).json is missing"))
  }

  /// One line for every case that fails. `run` returns the outputs it computed, by their keys.
  static func failures(
    _ unit: String, in data: Data, inputs: Set<String>, optional: Set<String> = [],
    run: (Object) throws -> Object
  ) -> [String] {
    guard let cases = try? JSONSerialization.jsonObject(with: data) as? [Object], !cases.isEmpty
    else { return ["\(unit): no cases"] }
    return cases.compactMap { object in
      guard let name = object["case"] as? String else { return "a case without a name" }
      do {
        guard object["unit"] as? String == unit else { return "\(name): not a case of \(unit)" }
        let outputs = try run(object)
        let known = inputs.union(outputs.keys).union(["unit", "case"])
        let keys = Set(object.keys).subtracting(optional)
        guard keys == known.subtracting(optional) else {
          return "\(name): unknown or missing field \(keys.symmetricDifference(known).sorted())"
        }
        for (key, value) in outputs {
          if let difference = difference(value, object[key] as Any, at: key) {
            return "\(name): \(difference)"
          }
        }
        return nil
      } catch {
        return "\(name): \(error)"
      }
    }
  }

  /// Runs the file of a unit and records every failing case.
  static func check(
    _ unit: String, inputs: Set<String>, optional: Set<String> = [],
    run: (Object) throws -> Object
  ) throws {
    for failure in failures(
      unit, in: try data(unit), inputs: inputs, optional: optional, run: run)
    {
      Issue.record(Comment(rawValue: failure))
    }
  }

  /// Where two JSON values differ. Numbers agree within 0.001, everything else exactly.
  static func difference(_ actual: Any, _ expected: Any, at path: String) -> String? {
    switch (actual, expected) {
    case (let a as Object, let e as Object):
      for key in Set(a.keys).union(e.keys).sorted() {
        // A missing optional and `null` are the same value, for the fields that may be `null`.
        if !["method", "transients"].contains(key), (a[key] == nil) != (e[key] == nil) {
          return "\(path).\(key): on one side only"
        }
        if let found = difference(a[key] ?? NSNull(), e[key] ?? NSNull(), at: "\(path).\(key)") {
          return found
        }
      }
      return nil
    case (let a as [Any], let e as [Any]):
      guard a.count == e.count else { return "\(path): \(a.count) entries, not \(e.count)" }
      return zip(a, e).enumerated().lazy
        .compactMap { difference($1.0, $1.1, at: "\(path)[\($0)]") }.first
    case (let a as NSNumber, let e as NSNumber) where isBool(a) == isBool(e):
      return abs(a.doubleValue - e.doubleValue) <= 0.001 ? nil : "\(path): \(a), not \(e)"
    case (let a as String, let e as String):
      return a == e ? nil : "\(path): \(a), not \(e)"
    case (is NSNull, is NSNull):
      return nil
    default:
      return "\(path): \(actual), not \(expected)"
    }
  }

  private static func isBool(_ number: NSNumber) -> Bool {
    CFGetTypeID(number) == CFBooleanGetTypeID()
  }

  struct Malformed: Error {
    let what: String
  }

  static func value<T>(_ object: Object, _ key: String, as type: T.Type = T.self) throws -> T {
    guard let value = object[key] as? T else { throw Malformed(what: "\(key) is not a \(T.self)") }
    return value
  }

  static func optionalDouble(_ object: Object, _ key: String) throws -> Double? {
    guard let raw = object[key] else { throw Malformed(what: "\(key) is missing") }
    return raw is NSNull ? nil : try value(object, key)
  }

  static func raw<T: RawRepresentable<String>>(_ object: Object, _ key: String) throws -> T {
    let text: String = try value(object, key)
    guard let known = T(rawValue: text) else { throw Malformed(what: "unknown \(key) \(text)") }
    return known
  }

  /// Decodes an input, and fails when the type drops or changes anything of it.
  static func decode<T: Codable>(_ json: Any, as type: T.Type = T.self) throws -> T {
    let decoded = try JSONDecoder().decode(
      T.self, from: JSONSerialization.data(withJSONObject: json))
    if let difference = difference(try encode(decoded), json, at: "\(T.self)") {
      throw Malformed(what: difference)
    }
    return decoded
  }

  static func encode<T: Encodable>(_ value: T) throws -> Any {
    try JSONSerialization.jsonObject(
      with: JSONEncoder().encode(value), options: .fragmentsAllowed)
  }
}
