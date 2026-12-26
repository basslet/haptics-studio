/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The clips under their headings: in a panel, or beside Play on an unfolded phone.
struct ClipList: View {
  let model: PlayModel
  /// Closes the panel; `nil` beside Play.
  let done: (() -> Void)?
  @Environment(\.dynamicTypeSize) private var typeSize

  var body: some View {
    VStack(spacing: 0) {
      if let done {
        PanelHeader(title: Text(verbatim: model.source), done: done)
      } else {
        Text(model.source)
          .inter(20, .semibold, .title3)
          .accessibilityAddTraits(.isHeader)
          .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
          .padding(.leading, 16)
      }
      ScrollView {
        LazyVStack(alignment: .leading, spacing: 2) {
          ForEach(Array(model.sections.enumerated()), id: \.offset) { _, section in
            if let title = section.title {
              Text(title)
                .inter(14, .semibold, .subheadline)
                .foregroundStyle(Colors.dimText.color)
                .accessibilityAddTraits(.isHeader)
                .padding(.horizontal, 16)
                .padding(.top, 10)
            }
            ForEach(section.clips) { row($0) }
          }
        }
      }
    }
    .padding(12)
    .foregroundStyle(Colors.text.color)
  }

  private func row(_ clip: RenderedClip) -> some View {
    let open = clip.id == model.openID
    let ring = Ring(shape: clip.shape, mode: .oneshot)
    return Button {
      model.open(clip.id)
      done?()
    } label: {
      HStack(spacing: 12) {
        Canvas { context, size in
          RingDrawing.draw(ring, lit: nil, style: .row, in: context, size: size)
        }
        .frame(width: 44, height: 44)
        .accessibilityHidden(true)
        // Where the text is large the length goes below the name.
        let layout =
          typeSize.isAccessibilitySize
          ? AnyLayout(VStackLayout(alignment: .leading))
          : AnyLayout(HStackLayout(spacing: 12))
        layout {
          Text(clip.name)
            .inter(17, .medium)
            .frame(maxWidth: .infinity, alignment: .leading)
          Text(Length.listText(lengthMs: clip.shape.lengthMs))
            .inter(15, .regular, .subheadline, tabular: true)
            .foregroundStyle(Colors.dimText.color)
        }
      }
      .padding(.horizontal, 16)
      .frame(minHeight: 56)
      .background(
        open ? Colors.touch.color.opacity(0.1) : .clear, in: RoundedRectangle(cornerRadius: 12)
      )
      .contentShape(Rectangle())
    }
    .buttonStyle(.plain)
    .accessibilityAddTraits(open ? .isSelected : [])
    .accessibilityIdentifier("row.\(clip.id)")
  }
}
