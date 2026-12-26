/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The frequency range, a track with a handle at each end; the system has no such control. A
/// sideways drag or a tap moves the nearer handle, a vertical drag scrolls the panel, and
/// `Simpler` keeps the two apart.
struct RangeSlider: View {
  let range: FrequencyRange
  /// The new range, and whether the person has let go.
  let change: (FrequencyRange, Bool) -> Void
  private static let handle: CGFloat = 28

  var body: some View {
    VStack(spacing: 0) {
      ViewThatFits(in: .horizontal) {
        HStack {
          Text("Frequency range")
          Spacer()
          value
        }
        VStack(alignment: .leading) {
          Text("Frequency range")
          value
        }
        .frame(maxWidth: .infinity, alignment: .leading)
      }
      .inter(16)
      track.frame(height: 48)
    }
    .padding(.horizontal, 16)
    .padding(.top, 10)
  }

  private var value: some View {
    Text("\(Int(range.low.rounded())) to \(Int(range.high.rounded())) %")
      .inter(16, tabular: true)
      .foregroundStyle(Colors.dimText.color)
  }

  private var track: some View {
    GeometryReader { area in
      let width = area.size.width - Self.handle
      let gradient = LinearGradient(
        colors: [Colors.low.color, Colors.high.color], startPoint: .leading, endPoint: .trailing)
      ZStack(alignment: .leading) {
        Capsule().fill(gradient).opacity(0.25).frame(height: 6).padding(.horizontal, 14)
        Capsule().fill(gradient).frame(height: 6).padding(.horizontal, 14)
          .mask(alignment: .leading) {
            Rectangle()
              .frame(width: width * (range.high - range.low) / 100)
              .offset(x: 14 + width * range.low / 100)
          }
        handle(.low, "Lowest frequency", width: width)
        handle(.high, "Highest frequency", width: width)
      }
      .frame(maxHeight: .infinity)
      .overlay {
        Track(range: range, inset: Self.handle / 2, change: change)
      }
    }
  }

  private func handle(_ end: Simpler.End, _ name: LocalizedStringKey, width: CGFloat) -> some View {
    let percent = end == .low ? range.low : range.high
    return Circle()
      .fill(Colors.touch.color)
      .frame(width: Self.handle, height: Self.handle)
      .frame(width: Self.handle, height: 48)
      .offset(x: width * percent / 100)
      .accessibilityElement()
      .accessibilityLabel(Text(name))
      .accessibilityIdentifier(end == .low ? "Lowest frequency" : "Highest frequency")
      .accessibilityValue(Text("\(Int(percent.rounded())) %"))
      .accessibilityAdjustableAction {
        change(Simpler.move(range, end, to: percent + ($0 == .increment ? 5 : -5)), true)
      }
  }
}

/// The fingers on the track, taken by UIKit: a SwiftUI drag keeps the panel from scrolling
/// even when it leaves a vertical swipe alone, and says nothing about a system cancel.
struct Track: UIViewRepresentable {
  let range: FrequencyRange
  /// Where the track begins and ends, from the view's edges.
  let inset: CGFloat
  let change: (FrequencyRange, Bool) -> Void

  func makeUIView(context: Context) -> Surface { Surface() }

  func updateUIView(_ surface: Surface, context: Context) {
    surface.range = range
    surface.inset = inset
    surface.change = change
  }

  final class Surface: UIView {
    var range = FrequencyRange(0, 100)
    var inset: CGFloat = 0
    var change: (FrequencyRange, Bool) -> Void = { _, _ in }
    /// The range before the finger came, and the handle it moves.
    private var held: (before: FrequencyRange, end: Simpler.End)?

    override init(frame: CGRect) {
      super.init(frame: frame)
      addGestureRecognizer(UIPanGestureRecognizer(target: self, action: #selector(panned)))
      addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(tapped)))
    }

    @available(*, unavailable) required init?(coder: NSCoder) { nil }

    /// Only a sideways movement is the slider's; any other scrolls the panel.
    override func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
      guard let pan = recognizer as? UIPanGestureRecognizer, pan.view === self else {
        return super.gestureRecognizerShouldBegin(recognizer)
      }
      let velocity = pan.velocity(in: self)
      return abs(velocity.x) > abs(velocity.y)
    }

    @objc private func panned(_ pan: UIPanGestureRecognizer) {
      let x = pan.location(in: self).x
      drag(pan.state, from: x - pan.translation(in: self).x, to: x)
    }

    @objc private func tapped(_ tap: UITapGestureRecognizer) {
      let x = tap.location(in: self).x
      drag(.began, from: x, to: x)
      drag(.ended, from: x, to: x)
    }

    /// The handle nearer to where the finger came down follows it. After a cancel the range
    /// is the one from before.
    func drag(_ state: UIGestureRecognizer.State, from start: CGFloat, to x: CGFloat) {
      if state == .began {
        let at = percent(start)
        held = (range, abs(at - range.low) < abs(at - range.high) ? .low : .high)
      }
      guard let held else { return }
      let done = state == .ended || state == .cancelled
      range =
        state == .cancelled
        ? held.before : Simpler.move(range, held.end, to: percent(x).rounded())
      change(range, done)
      if done { self.held = nil }
    }

    private func percent(_ x: CGFloat) -> Double {
      (x - inset) / (bounds.width - 2 * inset) * 100
    }
  }
}
