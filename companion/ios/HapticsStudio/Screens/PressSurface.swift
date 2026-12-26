/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI
import UIKit

/// Every finger on a shape, from touch down to its release or the system's cancel, with where
/// it is. SwiftUI's gestures tell neither fingers apart nor a cancel.
struct PressSurface: UIViewRepresentable {
  enum Outline {
    case circle
    /// A ring between two radii, as parts of the width.
    case band(from: CGFloat, to: CGFloat)
  }

  enum Event {
    /// `angle` is seen from the middle, in degrees, clockwise from 3 o'clock.
    case down(finger: Int, angle: Double)
    case move(finger: Int, angle: Double)
    case up(finger: Int)
    case cancel(finger: Int)
  }

  let shape: Outline
  let on: @MainActor (Event) -> Void

  func makeUIView(context: Context) -> Surface {
    let surface = Surface()
    surface.isMultipleTouchEnabled = true
    surface.addGestureRecognizer(Fingers())
    return surface
  }

  func updateUIView(_ surface: Surface, context: Context) {
    surface.shape = shape
    (surface.gestureRecognizers?.first as? Fingers)?.on = on
  }

  final class Surface: UIView {
    var shape = Outline.circle

    override func point(inside point: CGPoint, with event: UIEvent?) -> Bool {
      let radius = hypot(point.x - bounds.midX, point.y - bounds.midY)
      return switch shape {
      case .circle: radius <= bounds.width / 2
      case .band(let from, let to): radius >= from * bounds.width && radius <= to * bounds.width
      }
    }
  }

  /// A recognizer, not the view's own touches: a scroll view holds those back, and a press has
  /// to start on touch down.
  final class Fingers: UIGestureRecognizer {
    var on: (@MainActor (Event) -> Void)?
    private var fingers: [UITouch: Int] = [:]
    private var count = 0

    init() {
      super.init(target: nil, action: nil)
      cancelsTouchesInView = false
    }

    /// Nothing takes a touch away once it is down: no scrolling, no dragging of a panel.
    override func canBePrevented(by other: UIGestureRecognizer) -> Bool { false }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
      for touch in touches {
        count += 1
        fingers[touch] = count
        on?(.down(finger: count, angle: angle(touch)))
      }
      state = state == .possible ? .began : .changed
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent) {
      for touch in touches {
        if let finger = fingers[touch] { on?(.move(finger: finger, angle: angle(touch))) }
      }
      state = .changed
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent) {
      lift(touches) { .up(finger: $0) }
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent) {
      lift(touches) { .cancel(finger: $0) }
    }

    /// Also when the system resets the recognizer without a word about the touches.
    override func reset() {
      for finger in fingers.values { on?(.cancel(finger: finger)) }
      fingers = [:]
    }

    private func lift(_ touches: Set<UITouch>, _ event: (Int) -> Event) {
      for touch in touches {
        if let finger = fingers.removeValue(forKey: touch) { on?(event(finger)) }
      }
      if fingers.isEmpty { state = .ended }
    }

    private func angle(_ touch: UITouch) -> Double {
      guard let view else { return 0 }
      let point = touch.location(in: view)
      return atan2(point.y - view.bounds.midY, point.x - view.bounds.midX) * 180 / .pi
    }
  }
}
