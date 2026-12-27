/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// The lessons that are played, in the order and the words of the desktop's tutorials.
enum Lesson: CaseIterable {
  case basics, tips

  struct Step {
    let title: LocalizedStringResource
    let text: LocalizedStringResource
    /// One to three, by their ids in the clip library.
    let clips: [String]
  }

  var title: LocalizedStringResource {
    switch self {
    case .basics: "The basics"
    case .tips: "Design tips"
    }
  }

  var subtitle: LocalizedStringResource {
    switch self {
    case .basics: "Five steps"
    case .tips: "Four clips"
    }
  }

  var steps: [Step] {
    switch self {
    case .basics: Self.basicSteps
    case .tips: Self.tipSteps
    }
  }

  private static var basicSteps: [Step] {
    [
      Step(
        title: "What haptics are",
        text: """
          A small motor in a phone plays patterns, the way a speaker plays sound. \
          Three things shape a pattern: amplitude, frequency and emphasis.
          """,
        clips: ["kick"]),
      Step(
        title: "Amplitude",
        text: """
          Amplitude is how strong the vibration is: the longer the bar, the stronger. \
          Subtle suits what people feel often, like taps and footsteps.
          """,
        clips: ["strong", "subtle"]),
      Step(
        title: "Modulation",
        text: """
          Modulation is change over time. A vibration that builds up and fades feels more \
          natural than one that stays the same.
          """,
        clips: ["constant", "changing"]),
      Step(
        title: "Frequency",
        text: """
          Frequency is how fast the motor moves. Low, in blue, feels deep and smooth. \
          High, in pink, feels sharp and textured. \
          Sweep steps between the two, then glides.
          """,
        clips: ["low", "high", "sweep"]),
      Step(
        title: "Emphasis",
        text: """
          An emphasis point is a short, crisp click, drawn as a dot. These go from soft, \
          like a keyboard key, to sharp, like the button on the side of a phone.
          """,
        clips: ["three_clicks"]),
    ]
  }

  private static var tipSteps: [Step] {
    [
      Step(
        title: "A button",
        text: """
          Two parts, like pressing and letting go. The second one is higher, and that \
          says yes.
          """,
        clips: ["button"]),
      Step(
        title: "A step in snow",
        text: """
          Low frequency makes the ground feel soft. The small emphasis points are the snow \
          giving way under the foot.
          """,
        clips: ["snow"]),
      Step(
        title: "An old wooden box",
        text: """
          The lid creaks, then the latch shuts. The short silence before the latch lets \
          the motor rest, so the hit lands harder.
          """,
        clips: ["box"]),
      Step(
        title: "An oar in the water",
        text: """
          The pull is long and heavy. The drops off the oar are light, high clicks. \
          Turn the volume to zero and feel it again.
          """,
        clips: ["oar"]),
    ]
  }
}
