/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// Scroll: white moves out to the grip on the ring, and the middle reads out the time between
/// hits. The grip moves by what the finger moved.
struct ScrollDial: View {
  let model: PlayModel
  let side: CGFloat
  let colour: Color
  /// Where each finger was last.
  @State private var angles: [Int: Double] = [:]

  var body: some View {
    let dial = Dial(gripDeg: model.gripDeg, turned: model.turned)
    ZStack {
      Canvas { context, size in draw(dial, colour, in: context, size: size) }
      readout
        .frame(width: side * 0.5, height: side * 0.4)
    }
    .overlay {
      PressSurface(shape: .band(from: 0.3, to: 0.5)) { touched($0) }
    }
    .accessibilityElement()
    .accessibilityLabel(Text("Ring"))
    .accessibilityValue(Text("\(String(localized: value)) \(String(localized: unit))"))
    .accessibilityAdjustableAction { model.adjust($0 == .increment ? 1 : -1) }
    .accessibilityIdentifier("dial")
  }

  private func touched(_ event: PressSurface.Event) {
    switch event {
    case .down(let finger, let angle):
      angles[finger] = angle
      model.send(.press(finger: finger))
    case .move(let finger, let angle):
      guard let last = angles[finger] else { return }
      angles[finger] = angle
      // The short way round.
      model.turn((angle - last + 540).truncatingRemainder(dividingBy: 360) - 180, finger: finger)
    case .up(let finger):
      angles[finger] = nil
      model.send(.release(finger: finger))
    case .cancel(let finger):
      angles[finger] = nil
      model.send(.cancel(finger: finger))
    }
  }

  private var empty: Bool { (model.clip?.shape.lengthMs ?? 0) == 0 }

  private var value: LocalizedStringResource {
    if model.missing != nil { return "…" }
    if empty { return "Empty" }
    return model.gapMs.map { "\($0) ms" } ?? "Drag"
  }

  private var unit: LocalizedStringResource {
    if empty { return model.missing ?? "no haptics yet" }
    return model.gapMs == nil ? "the ring around" : "between hits"
  }

  private var readout: some View {
    VStack(spacing: 4) {
      Text(value)
        .inter(34, .semibold, .title1, tabular: true)
        .foregroundStyle(Colors.touch.color)
      Text(unit)
        .inter(15, .regular, .subheadline)
        .foregroundStyle(Colors.dimText.color)
    }
    .multilineTextAlignment(.center)
    // Inside the ring there is only so much room, however large the text is set.
    .minimumScaleFactor(0.4)
  }

  /// The colour of the clip's middle frequency, as it plays.
  static func colour(of ring: Ring) -> Color {
    let hues = ring.bars.compactMap(\.self).filter { $0.height > 0.05 }.map(\.hue)
    guard !hues.isEmpty else { return Color(white: 0.365) }
    return Colors.hues[Int((Double(hues.reduce(0, +)) / Double(hues.count)).rounded())].color
  }

  private func draw(_ dial: Dial, _ colour: Color, in context: GraphicsContext, size: CGSize) {
    let unit = min(size.width, size.height) / 364
    let centre = CGPoint(x: size.width / 2, y: size.height / 2)
    let radius = 146 * unit
    func point(_ degrees: Double, _ radius: CGFloat) -> CGPoint {
      let angle = degrees * .pi / 180
      return CGPoint(x: centre.x + cos(angle) * radius, y: centre.y + sin(angle) * radius)
    }
    func stroke(_ points: [CGPoint], _ colour: Color, _ width: CGFloat) {
      var path = Path()
      path.addLines(points)
      context.stroke(
        path, with: .color(colour),
        style: StrokeStyle(lineWidth: width, lineCap: .round, lineJoin: .round))
    }
    func disc(_ middle: CGPoint, _ radius: CGFloat) -> Path {
      Path(
        ellipseIn: CGRect(
          x: middle.x - radius, y: middle.y - radius, width: 2 * radius, height: 2 * radius))
    }
    context.stroke(disc(centre, radius), with: .color(Colors.card.color), lineWidth: 64 * unit)
    for (index, step) in dial.steps.enumerated() where step > 0 {
      let degrees = 30 * Double(index)
      stroke(
        [point(degrees, radius - 10 * unit), point(degrees, radius + 10 * unit)],
        colour.opacity(step == 2 ? 1 : 0.65), (step == 2 ? 9 : 6) * unit)
    }
    if dial.arrows {
      for direction in [-1.0, 1.0] {
        for (tail, tip) in [(21.2, 25.8), (28.6, 33.2)] {
          let from = dial.grip + direction * tail
          let to = dial.grip + direction * tip
          stroke(
            [point(from, radius - 9 * unit), point(to, radius), point(from, radius + 9 * unit)],
            Colors.touch.color.opacity(0.75), 4 * unit)
        }
      }
    }
    let grip = point(dial.grip, radius)
    context.fill(disc(grip, 29 * unit), with: .color(Colors.touch.color))
    // Three lines along the way it moves.
    let angle = dial.grip * .pi / 180
    let along = CGPoint(x: cos(angle), y: sin(angle))
    for offset in [-7.0, 0, 7] {
      let middle = CGPoint(x: grip.x - along.y * offset * unit, y: grip.y + along.x * offset * unit)
      stroke(
        [-9.0, 9].map {
          CGPoint(x: middle.x + along.x * $0 * unit, y: middle.y + along.y * $0 * unit)
        }, Colors.ink.color, 2.5 * unit)
    }
  }
}
