/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// This phone: a test tap, what the system reports, and what it does not reveal.
struct ThisPhoneScreen: View {
  /// Clicks from soft to sharp, without a sound.
  static let tap = "three_clicks"

  let model: PlayModel
  @State private var report: PhoneReport?
  @Environment(\.dynamicTypeSize) private var typeSize

  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: 18) {
        if model.hasHaptics {
          test
        } else {
          NoteLine(text: "This device has no haptics.", symbol: "iphone.slash", limit: true)
        }
        if let report { facts(report) }
        Text("iOS does not tell apps which motor is inside or which frequencies it can play.")
          .inter(15, .regular, .subheadline)
          .foregroundStyle(Colors.dimText.color)
          .fixedSize(horizontal: false, vertical: true)
          .padding(.horizontal, 16)
      }
      .padding(16)
      .column()
    }
    .foregroundStyle(Colors.text.color)
    .backBar("Settings", Text("This phone"))
    .onAppear {
      model.put(onStage: [Self.tap])
      read()
    }
    .task {
      let changes = NotificationCenter.default.notifications(
        named: .NSProcessInfoPowerStateDidChange
      ).map { _ in () }
      for await _ in changes { read() }
    }
  }

  private func read() { report = PhoneReport.read(hasHaptics: model.hasHaptics) }

  private var test: some View {
    let layout =
      typeSize.isAccessibilitySize
      ? AnyLayout(VStackLayout(spacing: 12)) : AnyLayout(HStackLayout(spacing: 18))
    return layout {
      PlayButton(model: model, voice: .lesson, diameter: 92, name: "Test tap", clipID: Self.tap)
      VStack(alignment: .leading, spacing: 4) {
        Text("Can you feel this?").inter(20, .semibold, .title3)
        Text("If not, check the vibration settings of your phone.")
          .inter(15, .regular, .subheadline)
          .foregroundStyle(Colors.dimText.color)
      }
      .fixedSize(horizontal: false, vertical: true)
    }
    .padding(18)
    .frame(maxWidth: .infinity, alignment: .leading)
    .background(Colors.card.color, in: RoundedRectangle(cornerRadius: 16))
  }

  @ViewBuilder private func facts(_ report: PhoneReport) -> some View {
    RowGroup(title: "Phone") {
      InfoRow(name: "Model", value: report.model)
      Divider()
      InfoRow(name: "System", value: report.system)
      Divider()
      InfoRow(name: "Low Power Mode", value: report.isLowPower ? on : off)
    }
    RowGroup(title: "Haptics") {
      InfoRow(name: "Custom haptics", value: report.hasHaptics ? yes : no)
      Divider()
      InfoRow(name: "Sound inside haptics", value: report.hasHapticAudio ? yes : no)
      if report.hasHaptics {
        Divider()
        InfoRow(name: "Intensity", value: PhoneReport.words(report.intensity))
        Divider()
        InfoRow(name: "Sharpness", value: PhoneReport.words(report.sharpness))
      }
    }
  }

  private var yes: String { String(localized: "Yes") }
  private var no: String { String(localized: "No") }
  private var on: String { String(localized: "On") }
  private var off: String { String(localized: "Off") }
}
