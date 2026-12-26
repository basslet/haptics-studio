/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The four modes.
struct ModePicker: View {
  let model: PlayModel

  private static let modes: [PlayMode] = [.oneshot, .hold, .loop, .scroll]

  var body: some View {
    Choices(values: Self.modes, selected: model.mode, name: Self.name) { model.mode = $0 }
  }

  private static func name(_ mode: PlayMode) -> LocalizedStringResource {
    switch mode {
    case .oneshot: "One-shot"
    case .hold: "Hold"
    case .loop: "Loop"
    case .scroll: "Scroll"
    }
  }
}

/// One of a few, side by side or, where the text is large, in two rows or one below the other.
struct Choices<Value: Hashable>: View {
  let values: [Value]
  let selected: Value
  let name: (Value) -> LocalizedStringResource
  let pick: (Value) -> Void

  var body: some View {
    ViewThatFits(in: .horizontal) {
      HStack(spacing: 0) { ForEach(values, id: \.self, content: button) }
      VStack(spacing: 0) {
        HStack(spacing: 0) { ForEach(values.prefix(2), id: \.self, content: button) }
        HStack(spacing: 0) { ForEach(values.dropFirst(2), id: \.self, content: button) }
      }
      VStack(spacing: 0) { ForEach(values, id: \.self, content: button) }
    }
    .padding(4)
    .background(Colors.chip.color, in: RoundedRectangle(cornerRadius: 28))
  }

  private func button(_ value: Value) -> some View {
    let selected = self.selected == value
    return Button {
      pick(value)
    } label: {
      Text(name(value))
        .inter(14, .semibold, .subheadline)
        .foregroundStyle(selected ? Colors.ink.color : Colors.text.color)
        .lineLimit(1)
        .fixedSize()
        .padding(.horizontal, 8)
        .frame(maxWidth: .infinity, minHeight: 48)
        .background(selected ? Colors.selected.color : .clear, in: Capsule())
        .contentShape(Capsule())
    }
    .accessibilityAddTraits(selected ? .isSelected : [])
  }
}

/// The way into the simulation, which also says when one is on.
struct SimplerButton: View {
  let model: PlayModel
  @Environment(\.dynamicTypeSize) private var typeSize

  var body: some View {
    let large = typeSize.isAccessibilitySize
    Button {
      model.panel = .simpler
    } label: {
      HStack(spacing: 8) {
        if !large { Image(systemName: "iphone") }
        Text(label(large: large))
          .multilineTextAlignment(.center)
          .fixedSize(horizontal: false, vertical: true)
        if !large { Image(systemName: "chevron.right").font(.footnote.weight(.semibold)) }
      }
      .inter(15, .semibold, .subheadline)
      .foregroundStyle(model.phones.selected == nil ? Colors.text.color : Colors.limit.color)
      .padding(.horizontal, 18)
      .frame(minHeight: 48)
      .background(Colors.card.color, in: Capsule())
    }
    .padding(.horizontal, 20)
    .accessibilityIdentifier("simpler")
  }

  private func label(large: Bool) -> LocalizedStringKey {
    switch model.phones.selected {
    case .midRange: "Like a mid-range phone"
    case .budget: "Like a budget phone"
    case .old: "Like an old phone"
    case nil: large ? "Simpler phone" : "Simulate a simpler phone"
    }
  }
}
