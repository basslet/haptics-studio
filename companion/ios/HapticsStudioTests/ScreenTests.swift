/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI
import Testing

@testable import HapticsStudio

private nonisolated let sizes = [
  CGSize(width: 375, height: 667), CGSize(width: 390, height: 844),
  CGSize(width: 466, height: 678), CGSize(width: 951, height: 669),
]

/// A screen of this part, with something on it that shows it is there.
private enum State: CaseIterable {
  case feel, volumeOff, choose, intro, find, none, address, code, refused, panel, paired, lost
  case older, noClips, settings
  case learn, step, pair, three, silent, soundOnly, own, thisPhone, noHapticsPhone
  case licences, licence

  var shown: String {
    switch self {
    case .feel, .volumeOff: "Skip"
    case .choose: "Try the demos"
    case .intro: "Continue"
    case .find: "Type the address instead"
    case .none: "Look again"
    case .address: "address"
    case .code: "code"
    case .refused: "Open settings"
    case .panel: "Disconnect"
    case .paired: "length"
    case .lost, .older: "note"
    case .noClips: "No clips yet"
    case .settings: "computer"
    case .learn: "learn.basics"
    case .step, .soundOnly: "lesson.kick"
    case .pair: "lesson.changing"
    case .three: "lesson.sweep"
    case .silent: "This device has no haptics, so there is nothing to feel here."
    case .own: "Open the download page"
    case .thisPhone: "lesson.three_clicks"
    case .noHapticsPhone: "This device has no haptics."
    case .licences: "Inter"
    case .licence: "Inter"
    }
  }
}

private let library: [RenderedClip] = {
  let library = try? ClipLibrary()
  return (library?.demos ?? []) + (library?.lessons ?? [])
}()

/// The screen of a state, over a recorded desktop.
private func screen(_ state: State) -> (AnyView, Paired) {
  let phone = Paired()
  let model = phone.model
  let flow = phone.pairing.connect
  let studio = Computer(name: "Studio *v2*", host: "192.168.100.200", port: 19999)
  func way(_ make: () -> Void) -> AnyView {
    flow.begin()
    flow.proceed()
    make()
    return AnyView(ConnectScreens(connect: flow, close: {}))
  }
  func shell() -> AnyView { AnyView(AppShell(model: model, pairing: phone.pairing)) }
  func paired(_ ids: [String] = ["a", "b"], older: Bool = false) {
    phone.connect(ids, older: older)
  }
  model.library = library
  switch state {
  case .feel, .volumeOff, .choose:
    let welcome = Welcome(UserDefaults(suiteName: "screen-\(UUID().uuidString)")!)
    if state == .volumeOff { model.forcedVolumeZero = true }
    if state == .choose { welcome.next() }
    model.isAtStart = state != .choose
    return (AnyView(StartScreens(model: model, welcome: welcome)), phone)
  case .intro:
    flow.begin()
    return (AnyView(ConnectScreens(connect: flow, close: {})), phone)
  case .find: return (way { phone.desk.onFound?(studio) }, phone)
  case .none: return (way { phone.desk.advance(Timing.searchMs) }, phone)
  case .address:
    return (
      way {
        flow.typeAddress()
        flow.address = "studio.example.com"
        flow.connectTyped()
      }, phone
    )
  case .code:
    return (
      way {
        flow.connect(to: studio)
        phone.desk.emit("auth_required")
        phone.desk.emit("auth_request", ["status": "error"])
      }, phone
    )
  case .refused:
    return (
      way {
        phone.desk.isRefused = true
        flow.connect(to: studio)
        phone.desk.close()
      }, phone
    )
  case .panel:
    paired()
    phone.desk.update("a", clip: "clipTrimmed")
    phone.desk.answerHaptics("a", clip: "clipTrimmed")
    phone.desk.answerSound("a")
    model.panel = .connect
    phone.pairing.apply()
    return (shell(), phone)
  case .paired:
    paired()
    return (shell(), phone)
  case .lost:
    paired()
    phone.lose()
    phone.advance(Timing.lostNoteMs)
    return (shell(), phone)
  case .older:
    paired(older: true)
    return (shell(), phone)
  case .noClips:
    paired([])
    return (shell(), phone)
  case .settings:
    paired()
    model.tab = .settings
    return (shell(), phone)
  case .learn, .step, .pair, .three, .silent, .soundOnly, .own:
    model.tab = .learn
    model.hasHaptics = state != .silent && state != .soundOnly
    switch state {
    case .step, .soundOnly: model.learnPath = [.step(.basics, 0)]
    case .pair, .silent: model.learnPath = [.step(.basics, 2)]
    case .three: model.learnPath = [.step(.basics, 3)]
    case .own: model.learnPath = [.makeYourOwn]
    default: break
    }
    return (shell(), phone)
  case .thisPhone, .noHapticsPhone, .licences, .licence:
    model.tab = .settings
    model.hasHaptics = state != .noHapticsPhone
    switch state {
    case .licences: model.settingsPath = [.licences]
    case .licence: model.settingsPath = [.licences, .licence(Licence.all[2])]
    default: model.settingsPath = [.phone]
    }
    return (shell(), phone)
  }
}

extension Screens {
  struct ScreenTests {
    private static let largest = DynamicTypeSize.accessibility5

    @Test(arguments: sizes, [false, true])
    func nothingIsCutOffOrTooSmallToTouch(_ size: CGSize, _ large: Bool) async throws {
      for state in State.allCases {
        let (view, phone) = screen(state)
        let window = try Hosted.window(
          size, view.dynamicTypeSize(large ? Self.largest : .large).preferredColorScheme(.dark))
        defer { window.isHidden = true }
        let elements = try await Hosted.settled(window, state.shown)
        if state == .panel {
          #expect(!elements.contains { $0.id == "play.play" }, "a screen reader stays in the panel")
        }
        // A licence text is long, some tabs have more rows than a small phone holds, and the
        // larger text of Learn leaves no room there for a note or for two buttons at the end.
        let long: [State] = [.settings, .learn, .thisPhone, .silent, .soundOnly, .own]
        let scrolls = large || state == .licence || size.height < 700 && long.contains(state)
        let scrollable = scrolls ? Self.scrolled(window) : []
        check(
          elements, size, "\(state) at \(size) \(large ? "largest" : "")",
          scrolls: scrolls, within: scrollable)
        if state == .noHapticsPhone {
          #expect(!elements.contains { $0.label.contains("Sound inside") }, "no haptics, no row")
        }
        // Learn and Settings stay one column when unfolded.
        if [State.learn, .settings].contains(state) {
          let row = state == .learn ? "learn.basics" : "computer"
          let width = elements.first { $0.id == row }?.frame.width ?? 0
          #expect(width > 0 && width <= 560, "\(state) at \(size)")
        }
        try Hosted.save(window, "\(state)-\(Int(size.width))\(large ? "-large" : "")")
        withExtendedLifetime(phone) {}
      }
    }

    private func check(
      _ elements: [Hosted.Element], _ size: CGSize, _ what: String, scrolls: Bool,
      within: [CGRect]
    ) {
      let tabs = ["Play", "Learn", "Settings"]
      // What the panel covers is not there for a finger. A way back may carry a tab's name: it
      // is at the top, where no tab bar is on a phone.
      let found = elements.filter {
        !$0.frame.isEmpty && !(tabs.contains($0.label) && $0.frame.minY > 100)
      }
      for element in found {
        let frame = element.frame
        let name = "\(what): \(element.label) \(frame)"
        #expect(frame.minX >= -0.5 && frame.maxX <= size.width + 0.5, "\(name)")
        if !scrolls {
          #expect(frame.maxY <= size.height + 0.5, "\(name)")
        } else if frame.maxY > size.height + 0.5 {
          let middle = CGPoint(x: frame.midX, y: frame.midY)
          #expect(within.contains { $0.contains(middle) }, "\(name) cannot be scrolled to")
        }
        // The scrim of the panel is the rest of the screen.
        // A field's box takes the finger around it; a test of the screens taps beside its text.
        if element.traits.contains(.button) {
          #expect(frame.width >= 47.5 && frame.height >= 47.5, "\(name)")
        }
      }
      guard !scrolls else { return }
      let apart = found.filter { $0.label != "Close" || $0.frame.width < size.width }
      for (index, one) in apart.enumerated() {
        for other in apart.dropFirst(index + 1) {
          if one.frame.insetBy(dx: -1, dy: -1).contains(other.frame)
            || other.frame.insetBy(dx: -1, dy: -1).contains(one.frame)
          {
            continue
          }
          let both = one.frame.intersection(other.frame)
          #expect(
            both.isNull || both.width < 1 || both.height < 1,
            "\(what): \(one.label) overlaps \(other.label)")
        }
      }
    }

    /// What each scroll view of the window can bring onto the screen.
    private static func scrolled(_ view: UIView) -> [CGRect] {
      let own = (view as? UIScrollView).map {
        [$0.convert(CGRect(origin: .zero, size: $0.contentSize), to: nil)]
      }
      return (own ?? []) + view.subviews.flatMap(scrolled)
    }

    /// A swipe that begins while the next screen slides in stops the stack from answering.
    @Test func theSwipeBackWaitsForTheSlide() async throws {
      let phone = Paired()
      let model = phone.model
      model.library = library
      model.tab = .learn
      model.learnPath = [.step(.basics, 0)]
      let window = try Hosted.window(
        CGSize(width: 390, height: 844), AppShell(model: model, pairing: phone.pairing))
      defer { window.isHidden = true }
      _ = try await Hosted.settled(window, "lesson.kick")
      func stack(_ controller: UIViewController?) -> UINavigationController? {
        if let stack = controller as? UINavigationController { return stack }
        return controller?.children.lazy.compactMap(stack).first
      }
      let navigation = try #require(stack(window.rootViewController))
      let gesture = try #require(navigation.interactivePopGestureRecognizer)
      func begins() -> Bool { gesture.delegate?.gestureRecognizerShouldBegin?(gesture) ?? false }
      #expect(begins())
      model.learnPath.append(.step(.basics, 1))
      try await Hosted.until("the slide") { navigation.transitionCoordinator != nil }
      #expect(!begins())
      try await Hosted.until("the end of the slide") { navigation.transitionCoordinator == nil }
      #expect(begins())
      withExtendedLifetime(phone) {}
    }

    @Test func theCountingSecondsRedrawNoRing() async throws {
      let phone = Paired()
      phone.connect(["a"])
      phone.desk.update("a", clip: "clipTrimmed")
      phone.desk.answerHaptics("a", clip: "clipTrimmed")
      phone.desk.answerSound("a")
      phone.pairing.apply()
      // The change as of now, on the clock the screen reads.
      phone.model.desk.change?.at = Date()
      let window = try Hosted.window(
        CGSize(width: 390, height: 844), AppShell(model: phone.model, pairing: phone.pairing))
      defer { window.isHidden = true }
      func line() -> String {
        Hosted.elements(window).first { $0.id == "length" }?.label ?? ""
      }
      _ = try await Hosted.settled(window, "play.play")
      let drawn = phone.model.ringsDrawn
      #expect(drawn > 0)
      let first = line()
      try await Hosted.until("a later age") { line() != first && line().contains("updated") }
      let second = line()
      try await Hosted.until("a later age still") { line() != second }
      #expect(phone.model.ringsDrawn == drawn)
    }
  }
}
