/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

#if DEBUG
  import Foundation

  /// A desktop made up for the tests of the screens: `-uiTest YES` never touches the network.
  /// `-desktop <state>` is `new` (a computer is found), `nothing`, `refused`, or a phone paired
  /// with it: `paired`, `lost`, `older`, `empty`, `noclips`.
  enum DebugDesktop {
    static let computer = Computer(name: "MacBook Pro", host: "192.168.1.20", port: 9999)
    private static var state: String {
      UserDefaults.standard.string(forKey: "desktop") ?? "new"
    }
    private static var demos: [RenderedClip] = []

    static func desktop(demos: [RenderedClip]) -> Desktop? {
      guard UserDefaults.standard.bool(forKey: "uiTest") else { return nil }
      Self.demos = demos
      var made: Desktop?
      let desktop = Desktop(
        finder: Found(state == "nothing" ? [] : [computer]),
        cache: ClipCache(folder: URL.temporaryDirectory.appending(path: "debug-desktop")),
        makeLink: { _ in Recorded { if let made { fill(made) } } },
        refusal: { _, answer in answer(state == "refused") },
        // No timer of the connection ever fires: nothing changes behind a picture.
        wait: { _, _ in })
      made = desktop
      return desktop
    }

    /// The states of a paired phone, reached the way a phone reaches them.
    static func pair(_ desktop: Desktop) {
      guard UserDefaults.standard.bool(forKey: "uiTest"),
        ["paired", "lost", "older", "empty", "noclips"].contains(state)
      else { return }
      desktop.connect(to: computer)
      if state == "lost" { (desktop.link as? Recorded)?.onEvent?(.closed) }
    }

    /// The project of the mockups, with the demos' shapes.
    private static let project: [(folder: String?, clips: [(String, Int?)])] = [
      (nil, [("can_drop", 0)]),
      ("Doors", [("drawer_open", 1), ("box_open", 2), ("gate_open", nil)]),
      ("Machines", [("engine_run", 3), ("servo", 4)]),
      ("Controls", [("toggle", 5)]),
    ]

    private static func fill(_ desktop: Desktop) {
      let groups = state == "noclips" ? [] : project
      let ids = groups.flatMap(\.clips).map(\.0)
      var message: [String: Any] = [
        "id": "debug", "name": "Objects", "currentClipId": state == "empty" ? "gate_open" : "",
        "clips": ids.map { ["clipId": $0, "name": $0, "lastUpdate": 1] },
        "groups": groups.map {
          ["name": $0.folder ?? "", "isFolder": $0.folder != nil, "clips": $0.clips.map(\.0)]
        },
      ]
      if state != "older" { message["protocol"] = 2.0 }
      if state != "empty" { message["currentClipId"] = "drawer_open" }
      (desktop.link as? Recorded)?.onEvent?(.message("current_project", message))
      // The demos have no clip of 50 ms or of 30 s.
      let made = DebugLaunch.testClips(demos.first)
      let lengths = ["toggle": made[1], "engine_run": made[2]]
      for (id, demo) in groups.flatMap(\.clips) {
        let source = lengths[id] ?? demo.map { demos[$0 % demos.count] }
        let empty = Shape(lengthMs: 0, amplitude: [], frequency: [], emphasis: [])
        desktop.clips[id] = RenderedClip(
          id: id, name: id, shape: source?.shape ?? empty, ahap: source?.ahap,
          withoutEmphasis: source?.withoutEmphasis, sound: source?.sound)
      }
      if ids.contains("drawer_open") {
        desktop.lastChange = Desktop.Change(
          clipID: "drawer_open", name: "drawer_open", at: Date(timeIntervalSinceNow: -4))
      }
    }

    private final class Found: Finder {
      var onFound: ((Computer) -> Void)?
      private let computers: [Computer]

      init(_ computers: [Computer]) { self.computers = computers }

      func start() {
        for computer in computers { onFound?(computer) }
      }

      func stop() {}
    }

    /// Asks for the code 4827 of a phone it does not know.
    private final class Recorded: Link {
      var onEvent: ((LinkEvent) -> Void)?
      private let project: () -> Void

      init(project: @escaping () -> Void) { self.project = project }

      func open() {
        switch DebugDesktop.state {
        case "refused": onEvent?(.closed)
        case "new", "nothing": onEvent?(.message("auth_required", nil))
        default: onEvent?(.message("auth_granted", nil))
        }
      }

      func close() {}

      func send(_ event: String, _ fields: [String: Any]?) {
        switch event {
        case "auth_request":
          if fields?["authCode"] as? String == "4827" {
            onEvent?(.message("auth_granted", nil))
          } else {
            onEvent?(.message("auth_request", ["status": "error"]))
          }
        case "current_project": project()
        default: break
        }
      }
    }
  }
#endif
