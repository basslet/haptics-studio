/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import SwiftUI
import Testing

@testable import HapticsStudio

/// What the lessons, This phone and Settings say comes from the app's files and the system.
struct LessonTests {
  private let source = URL(filePath: #filePath).deletingLastPathComponent()
    .appending(path: "..")

  @Test func everyStepPlaysClipsTheAppCarries() throws {
    let library = try ClipLibrary()
    let known = Set((library.demos + library.lessons).map(\.id))
    #expect(Lesson.allCases.map(\.steps.count) == [5, 4])
    for step in Lesson.allCases.flatMap(\.steps) {
      #expect((1...3).contains(step.clips.count))
      #expect(known.isSuperset(of: step.clips), "\(step.clips)")
    }
    #expect(known.contains(ThisPhoneScreen.tap))
    let lessons = Set(Lesson.allCases.flatMap(\.steps).flatMap(\.clips))
    #expect(lessons.isSuperset(of: library.lessons.map(\.id)), "no lesson clip is left out")
  }

  @Test func everyStepPlaysItsOwnClipsInOrder() {
    #expect(
      Lesson.basics.steps.map(\.clips) == [
        ["kick"], ["strong", "subtle"], ["constant", "changing"], ["low", "high", "sweep"],
        ["three_clicks"],
      ])
    #expect(Lesson.tips.steps.map(\.clips) == [["button"], ["snow"], ["box"], ["oar"]])
  }

  /// A frame test cannot see a word cut short on a button.
  @Test func withTheLargestTextEveryWordOnAButtonFits() throws {
    let library = try ClipLibrary()
    let font = Inter.uiFont(20, .semibold, .title3, .accessibility5)
    let all = library.demos + library.lessons
    for step in Lesson.allCases.flatMap(\.steps) where step.clips.count > 1 {
      // A small iPhone with its display zoomed: 320 wide, less the margins of the column and of the card.
      let diameter = PlayButton.diameter(of: step.clips.count, in: 320 - 2 * 24 - 2 * 8)
      let room = diameter * (1 - 2 * PlayButton.captionPadding)
      for clip in all where step.clips.contains(clip.id) {
        let width = (clip.name as NSString).size(withAttributes: [.font: font]).width
        // With room to spare: a word that only just fits is still cut.
        #expect(width * PlayButton.captionScale <= room * 0.9, "\(clip.name)")
      }
    }
  }

  @Test func aPhoneWithoutHapticsIsToldSoAndGivesNoLimits() {
    let report = PhoneReport.read(hasHaptics: false)
    #expect(!report.hasHaptics && report.intensity == nil && report.sharpness == nil)
    #expect(PhoneReport.words(nil) == "Unknown")
    #expect(PhoneReport.words(0...1) == "0 to 1")
    #expect(!report.model.isEmpty && report.system.contains(" "))
  }

  @Test func theVersionIsTheBuilds() {
    let built = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String
    #expect(SettingsScreen.version == built)
    #expect(SettingsScreen.version.wholeMatch(of: /\d+(\.\d+)*/) != nil)
  }

  /// A library added later fails here until its text is among the licences.
  @Test func everyPackageTheAppLinksHasItsTextAmongTheLicences() throws {
    struct Resolved: Decodable {
      struct Pin: Decodable { let identity: String }
      let pins: [Pin]
    }
    let file = source.appending(
      path: "HapticsStudio.xcodeproj/project.xcworkspace/xcshareddata/swiftpm/Package.resolved")
    let pins = try JSONDecoder().decode(Resolved.self, from: Data(contentsOf: file)).pins
    #expect(pins.count > 1)
    for pin in pins {
      #expect(Licence.all.contains { $0.file == "\(pin.identity).txt" }, "\(pin.identity)")
    }
  }

  @Test func theLicencesAreShownFromTheFilesAsTheyAre() throws {
    for licence in Licence.all {
      #expect(try licence.text().count > 100, "\(licence.file)")
    }
    let originals = [
      "LICENSE": "../../LICENSE", "clips/LICENSE.txt": "../shared/clips/LICENSE.txt",
      "OFL.txt": "HapticsStudio/Fonts/OFL.txt",
    ]
    for (shown, original) in originals {
      let licence = try #require(Licence.all.first { $0.file == shown })
      let kept = try String(contentsOf: source.appending(path: original), encoding: .utf8)
      #expect(try licence.text() == kept, "\(shown)")
    }
  }

  private func shown(_ file: String) throws -> [String] {
    let licence = try #require(Licence.all.first { $0.file == file })
    return Licence.unwrapped(try licence.text()).split(separator: "\n").map(String.init)
  }

  @Test func noWordOfAnyLicenceChanges() throws {
    for licence in Licence.all {
      let text = try licence.text()
      #expect(
        Licence.unwrapped(text).split(whereSeparator: \.isWhitespace)
          == text.split(whereSeparator: \.isWhitespace), "\(licence.file)")
    }
  }

  @Test func aParagraphOfALicenceIsOneLine() throws {
    let spots = [
      ("LICENSE", "Permission is hereby", "following conditions:"),
      ("LICENSE", "THE SOFTWARE IS", "SOFTWARE."),
      ("starscream.txt", "      \"Legal Entity\"", "of such entity."),
      ("starscream.txt", "      (a) You must", "this License; and"),
      ("socket.io-client-swift.txt", "Permission is hereby", "following conditions:"),
      ("OFL.txt", "The OFL allows", "or their derivatives."),
      ("OFL.txt", "3) No Modified", "presented to the users."),
      ("clips/LICENSE.txt", "Licensed under", "by/4.0/."),
    ]
    for (file, start, end) in spots {
      #expect(try shown(file).contains { $0.hasPrefix(start) && $0.hasSuffix(end) }, "\(start)")
    }
  }

  @Test func headingsListItemsAndCopyrightLinesStayOnTheirOwn() throws {
    let own = [
      "LICENSE": ["MIT License", "Copyright (c) Meta Platforms, Inc. and affiliates."],
      "starscream.txt": [
        "Apache License", "Version 2.0, January 2004", "http://www.apache.org/licenses/",
        "Copyright (c) 2014-2023 Dalton Cherry.", "1. Definitions.",
      ],
      "socket.io-client-swift.txt": [
        "Copyright (c) 2014-2015 Erik Little", "Starscream", "----------", "Apache License",
      ],
      "OFL.txt": [
        "SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007", "PREAMBLE", "DEFINITIONS",
        "PERMISSION AND CONDITIONS",
      ],
      "clips/LICENSE.txt": [
        "License for Meta XR Haptics Studio Haptic Packs",
        "Copyright (c) 2015, Oculus VR, LLC. All rights reserved.",
      ],
    ]
    for (file, lines) in own {
      let there = try shown(file).map { $0.trimmingCharacters(in: .whitespaces) }
      for line in lines { #expect(there.contains(line), "\(file): \(line)") }
    }
    for item in ["A. ", "B. ", "C. "] {
      #expect(try shown("clips/LICENSE.txt").filter { $0.hasPrefix(item) }.count == 1)
    }
  }

  /// Every file the built app holds, but for the tests Xcode puts beside it.
  @Test func theBuiltAppNamesNoOtherPhonePlatform() throws {
    let bundle = Bundle.main.bundleURL
    let files = try #require(
      FileManager.default.enumerator(at: bundle, includingPropertiesForKeys: [.isRegularFileKey]))
    var searched: [String] = []
    for case let file as URL in files {
      if file.lastPathComponent == "PlugIns" { files.skipDescendants() }
      guard try file.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile == true else {
        continue
      }
      var data = try Data(contentsOf: file)
      // Compiled strings hold some words in two bytes a letter, which reading them undoes.
      if ["strings", "stringsdict", "plist"].contains(file.pathExtension),
        let list = try? PropertyListSerialization.propertyList(from: data, format: nil)
      {
        data = Data("\(list)".utf8)
      }
      let letters = Data(data.map { (65...90).contains($0) ? $0 + 32 : $0 })
      #expect(letters.range(of: Data("android".utf8)) == nil, "\(file.lastPathComponent)")
      searched.append(file.lastPathComponent)
    }
    #expect(searched.contains("Localizable.strings") && searched.contains("HapticsStudio"))
    #expect(searched.contains("kick.json") && searched.contains("starscream.txt"))
  }
}
