/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The frequency range, a track with a handle at each end; the system has no such control. The
/// nearer handle follows the finger, and `Simpler` keeps the two apart.
struct RangeSlider: View {
  let range: FrequencyRange
  /// The new range, and whether the person has let go.
  let change: (FrequencyRange, Bool) -> Void
  @State private var moving: Simpler.End?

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
      .contentShape(Rectangle())
      .gesture(
        DragGesture(minimumDistance: 0)
          .onChanged { move(to: ($0.location.x - 14) / width * 100, done: false) }
          .onEnded {
            move(to: ($0.location.x - 14) / width * 100, done: true)
            moving = nil
          })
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

  private func move(to percent: Double, done: Bool) {
    let end =
      moving
      ?? (abs(percent - range.low) < abs(percent - range.high) ? .low : .high)
    moving = end
    change(Simpler.move(range, end, to: percent.rounded()), done)
  }
}
