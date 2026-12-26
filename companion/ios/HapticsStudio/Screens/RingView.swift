/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The measures of a ring, as parts of its diameter.
nonisolated struct RingStyle: Sendable {
  /// Where the bars begin, and how long the strongest is.
  let inner, bar: CGFloat
  /// From a bar's end to its emphasis dot.
  let gap: CGFloat
  let line: CGFloat
  /// The length of the shortest bar.
  let stub: CGFloat
  /// How many bars one stroke stands for, where the ring is too small for each.
  var group = 1

  static let large = RingStyle(
    inner: 106 / 364, bar: 52 / 364, gap: 11 / 364, line: 4.5 / 364, stub: 3 / 364)
  static let start = RingStyle(
    inner: 207 / 600, bar: 104 / 600, gap: 16 / 600, line: 8 / 600, stub: 6 / 600)
  static let panel = RingStyle(
    inner: 46 / 156, bar: 20 / 156, gap: 5 / 156, line: 2.8 / 156, stub: 3 / 156)
  static let row = RingStyle(
    inner: 0.2, bar: 0.16, gap: 0.035, line: 1.9 / 44, stub: 2 / 44, group: 2)
}

/// The only custom drawing of the app: the bars and dots of a clip.
nonisolated enum RingDrawing {
  /// `lit` is `nil` while nothing plays; else the unlit bars are dimmed.
  static func draw(
    _ ring: Ring, lit: [Bool]?, style: RingStyle, in context: GraphicsContext, size: CGSize
  ) {
    let side = min(size.width, size.height)
    let centre = CGPoint(x: size.width / 2, y: size.height / 2)
    let inner = side * style.inner
    let width = side * style.line
    let stub = side * style.stub
    func point(_ bar: Int, _ radius: CGFloat) -> CGPoint {
      let angle = Double(bar) / Double(ring.bars.count) * 2 * .pi - .pi / 2
      return CGPoint(x: centre.x + cos(angle) * radius, y: centre.y + sin(angle) * radius)
    }
    func line(_ bar: Int, _ from: CGFloat, _ to: CGFloat, _ colour: Color, _ width: CGFloat) {
      var path = Path()
      path.move(to: point(bar, from))
      path.addLine(to: point(bar, to))
      context.stroke(
        path, with: .color(colour), style: StrokeStyle(lineWidth: width, lineCap: .round))
    }
    for (index, bar) in ring.bars.enumerated() {
      guard index % style.group == 0 else { continue }
      guard var bar else {
        line(index, inner, inner + 1, Color(white: 0.365), width * 0.7)
        continue
      }
      for next in ring.bars[index..<min(index + style.group, ring.bars.count)] {
        bar.height = max(bar.height, next?.height ?? 0)
      }
      let isLit = lit?[index] ?? false
      let colour = Colors.hues[bar.hue].color.opacity(lit == nil || isLit ? 1 : 0.28)
      let end = inner + stub + side * style.bar * bar.height
      line(index, inner, end, colour, isLit ? width * 1.6 : width)
    }
    for dot in ring.dots {
      let height = ring.bars[dot.bar]?.height ?? 0
      let isLit = lit?[dot.bar] ?? false
      let colour = Colors.emphasis.color.opacity(lit == nil || isLit ? 1 : 0.28)
      let top = inner + stub + side * style.bar * max(height, dot.strength) + side * style.gap
      line(dot.bar, inner + stub + side * style.bar * height, top, colour, width * 0.5)
      line(dot.bar, top, top, colour, width * (isLit ? 2.4 : 1.6))
    }
  }
}

/// The ring of one button. It alone redraws with every frame while its clip plays.
struct LiveRing: View {
  let model: PlayModel
  let voice: PlayModel.Voice
  let style: RingStyle
  /// The clip on stage that this ring draws; `nil` where the voice has one clip.
  var clipID: String?

  var body: some View {
    // A screen below, seen during a swipe back, keeps its own clip.
    let mine = clipID == nil || clipID == model.stagedID
    let playing = mine && model.lit?.voice == voice && model.frozenMs == nil
    let clip = mine ? model.shown(voice) : model.library.first { $0.id == clipID }
    let ring = model.ring(voice, of: clip)
    TimelineView(.animation(paused: !playing)) { _ in
      let lit = mine ? model.elapsed(voice).map { ring.lit(elapsedMs: $0) } : nil
      Canvas { context, size in
        #if DEBUG
          MainActor.assumeIsolated { model.ringsDrawn += 1 }
        #endif
        RingDrawing.draw(ring, lit: lit, style: style, in: context, size: size)
      }
    }
    .accessibilityHidden(true)
  }
}

/// The ring and, in its middle, what is pressed.
struct RingArea: View {
  let model: PlayModel

  var body: some View {
    GeometryReader { area in
      let side = max(0, min(area.size.width - 26, area.size.height))
      Group {
        if model.mode == .scroll {
          // Worked out here, which does not follow the grip: it reads every point of the clip.
          ScrollDial(
            model: model, side: side,
            colour: ScrollDial.colour(of: model.ring(.play, of: model.clip)))
        } else {
          ZStack {
            LiveRing(model: model, voice: .play, style: .large)
            PlayButton(model: model, voice: .play, diameter: side * 170 / 364)
          }
        }
      }
      .frame(width: side, height: side)
      .position(x: area.size.width / 2, y: area.size.height / 2)
    }
  }
}
