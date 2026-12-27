/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// One step of a lesson: what is pressed, and one idea in a few lines.
struct LessonScreen: View {
  let model: PlayModel
  let lesson: Lesson
  let index: Int

  private var step: Lesson.Step { lesson.steps[index] }
  private var isLast: Bool { index == lesson.steps.count - 1 }

  var body: some View {
    // What is pressed gives way first; only where the text alone does not fit does it scroll.
    ViewThatFits(in: .vertical) {
      column
      ScrollView { column }
    }
    .background(Colors.background.color)
    .foregroundStyle(Colors.text.color)
    .backBar(index == 0 ? "Learn" : "Back", Text("\(index + 1) of \(lesson.steps.count)"))
    // The card with its buttons needs the room.
    .toolbar(.hidden, for: .tabBar)
  }

  private var column: some View {
    VStack(alignment: .leading, spacing: 14) {
      card
        .layoutPriority(1)
      if !model.hasHaptics { noHaptics }
      PageTitle(text: step.title)
        .padding(.top, 16)
      Paragraph(text: Text(step.text), isLesson: true)
      Spacer(minLength: 0)
      BigButton(title: isLast ? "Done" : "Next") {
        if isLast {
          model.learnPath = []
        } else {
          model.push(.step(lesson, index + 1), on: .step(lesson, index))
        }
      }
    }
    .padding(.horizontal, 24)
    .padding(.vertical, 12)
    .column()
  }

  private var card: some View {
    let several = step.clips.count > 1
    let height: CGFloat = several ? 220 : 200
    return Group {
      if several {
        row
      } else if let id = step.clips.first {
        ring(id)
      }
    }
    .padding(8)
    .frame(maxWidth: .infinity, minHeight: height, idealHeight: height, maxHeight: 364)
    .background(Colors.card.color, in: RoundedRectangle(cornerRadius: 20))
  }

  private var row: some View {
    GeometryReader { area in
      let diameter = PlayButton.diameter(of: step.clips.count, in: area.size.width)
      HStack(spacing: 0) {
        ForEach(step.clips, id: \.self) { button($0, diameter).frame(maxWidth: .infinity) }
      }
      .frame(width: area.size.width, height: area.size.height)
    }
  }

  private func ring(_ id: String) -> some View {
    GeometryReader { area in
      let side = max(0, min(area.size.width, area.size.height))
      ZStack {
        LiveRing(model: model, voice: .lesson, style: .large, clipID: id)
        PlayButton(
          model: model, voice: .lesson, diameter: side * 170 / 364, caption: name(id), clipID: id)
      }
      .frame(width: side, height: side)
      .position(x: area.size.width / 2, y: area.size.height / 2)
    }
  }

  /// One of those to compare, with its bars.
  private func button(_ id: String, _ diameter: CGFloat) -> some View {
    VStack(spacing: 20) {
      if let clip = model.library.first(where: { $0.id == id }) {
        LessonBars(model: model, clip: clip)
          .frame(maxWidth: 152, minHeight: 56, idealHeight: 56, maxHeight: 104)
          // The margin keeps the bars of neighbours apart.
          .padding(.horizontal, 8)
      }
      PlayButton(
        model: model, voice: .lesson, diameter: diameter, caption: name(id),
        clipID: id)
    }
  }

  private func name(_ id: String) -> String {
    model.library.first { $0.id == id }?.name ?? ""
  }

  /// What the motor reports: a step whose clips have no sound has then nothing to show.
  private var noHaptics: some View {
    let clips = model.library.filter { step.clips.contains($0.id) }
    let silent = clips.allSatisfy { $0.sound == nil }
    return NoteLine(
      text: silent
        ? "This device has no haptics, so there is nothing to feel here."
        : "No haptics on this device, only sound.",
      symbol: "iphone.slash", limit: true)
  }
}

/// A clip as a row of bars, lit as it plays: longer is stronger, the colour is the frequency.
struct LessonBars: View {
  private static let count = 16

  let model: PlayModel
  let clip: RenderedClip

  var body: some View {
    // A turn of this ring is the clip, whatever its length.
    let ring = Ring(shape: clip.shape, mode: .loop)
    let playing = model.lit?.voice == .lesson && model.lit?.clip.id == clip.id
    TimelineView(.animation(paused: !playing)) { _ in
      let elapsed = playing ? model.elapsed(.lesson) : nil
      let lit = elapsed.map {
        ring.lit(elapsedMs: min($0, Double(clip.shape.lengthMs) - 1))
      }
      Canvas { context, size in draw(ring, lit: lit, in: context, size: size) }
    }
    .accessibilityHidden(true)
  }

  private func draw(_ ring: Ring, lit: [Bool]?, in context: GraphicsContext, size: CGSize) {
    let gap = size.width / CGFloat(Self.count)
    let width = gap * 0.55
    for index in 0..<Self.count {
      let at = index * (Constants.barCount - 1) / (Self.count - 1)
      let x = gap * (CGFloat(index) + 0.5)
      var path = Path()
      guard let bar = ring.stroke(from: at, group: 1) else {
        path.move(to: CGPoint(x: x, y: size.height - width / 2))
        path.addLine(to: CGPoint(x: x, y: size.height - width / 2 - 1))
        context.stroke(
          path, with: .color(Color(white: 0.365)),
          style: StrokeStyle(lineWidth: width * 0.7, lineCap: .round))
        continue
      }
      path.move(to: CGPoint(x: x, y: size.height - width / 2))
      path.addLine(
        to: CGPoint(x: x, y: size.height - width / 2 - (size.height - width) * bar.height))
      let dim = lit.map { !$0[at] } ?? false
      context.stroke(
        path, with: .color(Colors.hues[bar.hue].color.opacity(dim ? 0.28 : 1)),
        style: StrokeStyle(lineWidth: width, lineCap: .round))
    }
  }
}
