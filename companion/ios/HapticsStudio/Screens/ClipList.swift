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
        PanelHeader(title: Text(verbatim: model.source), subtitle: onComputer, done: done)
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
          if model.project != nil, !model.clips.isEmpty {
            Text("Picking a clip here also opens it on the computer.")
              .inter(15, .regular, .subheadline)
              .foregroundStyle(Colors.dimText.color)
              .fixedSize(horizontal: false, vertical: true)
              .padding(.horizontal, 16)
              .padding(.vertical, 10)
          }
        }
      }
    }
    .padding(12)
    .foregroundStyle(Colors.text.color)
  }

  private var onComputer: String? {
    guard model.project != nil, let computer = model.desk.computer else { return nil }
    let clips = String(localized: "\(model.clips.count) clips")
    return String(localized: "\(clips) on \(computer)")
  }

  /// The length, or why there is none yet.
  private func value(of clip: RenderedClip) -> LocalizedStringResource {
    if clip.shape.lengthMs == 0 {
      switch model.desk.states[clip.id] {
      case .loading: return "loading"
      case .failed: return "could not be loaded"
      case .loaded, .noSound, nil: break
      }
    }
    return Length.listText(lengthMs: clip.shape.lengthMs)
  }

  private func row(_ clip: RenderedClip) -> some View {
    let open = clip.id == model.openID
    let changed = model.desk.change?.clipID == clip.id
    return Button {
      model.open(clip.id)
      done?()
    } label: {
      HStack(spacing: 12) {
        MiniRing(shape: clip.shape, side: 44)
        // Where the text is large the length goes below the name.
        let layout =
          typeSize.isAccessibilitySize
          ? AnyLayout(VStackLayout(alignment: .leading))
          : AnyLayout(HStackLayout(spacing: 12))
        layout {
          VStack(alignment: .leading, spacing: 2) {
            Text(clip.name)
              .inter(17, .medium)
            if changed { age(of: clip.id) }
          }
          .frame(maxWidth: .infinity, alignment: .leading)
          Text(value(of: clip))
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
    // Without the age, which changes by itself: a screen reader would never end.
    .accessibilityLabel(
      Text(verbatim: "\(clip.name), \(String(localized: value(of: clip)))")
    )
    .accessibilityValue(changed ? Text("Updated") : Text(verbatim: ""))
    .accessibilityAddTraits(open ? .isSelected : [])
    .accessibilityIdentifier("row.\(clip.id)")
  }

  /// It alone redraws as the seconds pass.
  private func age(of id: String) -> some View {
    TimelineView(.periodic(from: .now, by: 1)) { context in
      if let seconds = model.changeAge(of: id, at: context.date) {
        Text("Updated \(String(localized: Age.text(seconds: seconds)))")
          .inter(14, .regular, .subheadline, tabular: true)
          .foregroundStyle(Colors.dimText.color)
      }
    }
  }
}

/// The small ring of a clip.
struct MiniRing: View {
  let shape: Shape
  let side: CGFloat

  var body: some View {
    let ring = Ring(shape: shape, mode: .oneshot)
    Canvas { context, size in
      RingDrawing.draw(ring, lit: nil, style: .row, in: context, size: size)
    }
    .frame(width: side, height: side)
    .accessibilityHidden(true)
  }
}
