/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// Three simpler phones to pick from, each with four settings, beside the clip as designed.
struct SimplerPanel: View {
  let model: PlayModel
  @Environment(\.dynamicTypeSize) private var typeSize

  private static let phones: [Simpler.Phone?] = [nil, .midRange, .budget, .old]

  var body: some View {
    VStack(spacing: 0) {
      PanelHeader(title: "Simulate a simpler phone") { model.panel = nil }
      ScrollView {
        VStack(alignment: .leading, spacing: 8) {
          picker
          buttons
          if let selected = model.phones.selected {
            settings(model.phones.settings(selected))
            footer
          } else {
            Text(
              "Pick a phone to feel what is left of your clip on simpler hardware. "
                + "You can change each of the three, and your settings are kept."
            )
            .inter(17)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, 16)
            .padding(.vertical, 4)
          }
        }
        .padding(.horizontal, 4)
      }
    }
    .padding(12)
    .foregroundStyle(Colors.text.color)
  }

  private var picker: some View {
    ViewThatFits(in: .horizontal) {
      HStack(spacing: 0) { ForEach(Self.phones, id: \.self, content: segment) }
      VStack(spacing: 0) { ForEach(Self.phones, id: \.self, content: segment) }
    }
    .padding(4)
    .background(Colors.chip.color, in: RoundedRectangle(cornerRadius: 28))
  }

  private func segment(_ phone: Simpler.Phone?) -> some View {
    let selected = model.phones.selected == phone
    return Button {
      model.pick(phone)
    } label: {
      Text(Self.name(phone))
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

  private static func name(_ phone: Simpler.Phone?) -> LocalizedStringResource {
    switch phone {
    case .midRange: "Mid-range"
    case .budget: "Budget"
    case .old: "Old"
    case nil: "Off"
    }
  }

  private var buttons: some View {
    // Side by side, or one below the other where their names need the width.
    let layout =
      typeSize.isAccessibilitySize
      ? AnyLayout(VStackLayout(spacing: 8)) : AnyLayout(HStackLayout(alignment: .top, spacing: 0))
    return layout {
      side(.designed, "As designed")
      if let selected = model.phones.selected { side(.simpler, Self.name(selected)) }
    }
    .padding(.vertical, 8)
    .background(Colors.chip.color, in: RoundedRectangle(cornerRadius: 16))
  }

  private func side(_ voice: PlayModel.Voice, _ name: LocalizedStringResource) -> some View {
    VStack(spacing: 2) {
      ZStack {
        LiveRing(model: model, voice: voice, ring: model.ring(voice), style: .panel)
        PlayButton(model: model, voice: voice, diameter: 72, name: name)
      }
      .frame(width: 156, height: 156)
      Text(name)
        .inter(15, .semibold, .subheadline)
        .multilineTextAlignment(.center)
        .fixedSize(horizontal: false, vertical: true)
    }
    .frame(maxWidth: .infinity)
  }

  private func settings(_ settings: Settings) -> some View {
    VStack(spacing: 0) {
      toggle("Fixed strength", settings, \.fixedStrength)
      Divider()
      toggle("Fixed frequency", settings, \.fixedFrequency)
      Divider()
      toggle("Emphasis points", settings, \.emphasis)
      Divider()
      RangeSlider(range: settings.range) { range, done in
        var next = settings
        next.range = range
        model.change(next, applying: done)
      }
    }
    .background(Colors.chip.color, in: RoundedRectangle(cornerRadius: 14))
  }

  private func toggle(
    _ label: LocalizedStringKey, _ settings: Settings, _ key: WritableKeyPath<Settings, Bool>
  ) -> some View {
    Toggle(
      isOn: Binding(
        get: { settings[keyPath: key] },
        set: {
          var next = settings
          next[keyPath: key] = $0
          model.change(next)
        })
    ) {
      Text(label).inter(16)
    }
    .toggleStyle(RowToggle())
  }

  private var footer: some View {
    HStack {
      Text("The sound stays the same.")
        .inter(15, .regular, .subheadline)
        .foregroundStyle(Colors.dimText.color)
        .fixedSize(horizontal: false, vertical: true)
      Spacer(minLength: 8)
      if model.phones.isChanged {
        Button {
          model.reset()
        } label: {
          Text("Reset")
            .inter(15, .semibold, .subheadline)
            .frame(minWidth: 64, minHeight: 48)
        }
      }
    }
    .padding(.leading, 16)
  }
}

/// The system's switch, with the whole row to touch.
private struct RowToggle: ToggleStyle {
  func makeBody(configuration: Configuration) -> some View {
    Button {
      configuration.isOn.toggle()
    } label: {
      HStack(spacing: 12) {
        configuration.label
          .frame(maxWidth: .infinity, alignment: .leading)
          .fixedSize(horizontal: false, vertical: true)
        Toggle("", isOn: configuration.$isOn)
          .labelsHidden()
          .tint(Colors.selected.color)
          .allowsHitTesting(false)
      }
      .padding(.horizontal, 16)
      .frame(minHeight: 48)
      .contentShape(Rectangle())
    }
    .buttonStyle(.plain)
    .accessibilityRepresentation {
      Toggle(isOn: configuration.$isOn) { configuration.label }
    }
  }
}
