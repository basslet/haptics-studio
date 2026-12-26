/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI
import UIKit

extension View {
  /// The top of a screen behind a tab: the way back with the name of where it leads, and at the
  /// other end where this is. The system's own bar is smaller to touch than the design asks.
  func backBar(_ back: LocalizedStringKey, _ here: Text) -> some View {
    modifier(BackBar(back: back, here: here))
  }

  /// The system's swipe back, which goes off with the system's bar. Every screen of a stack
  /// carries it, the first one too.
  func backSwipe() -> some View {
    background(BackSwipe().frame(width: 0, height: 0).accessibilityHidden(true))
  }
}

private struct BackBar: ViewModifier {
  let back: LocalizedStringKey
  let here: Text
  @Environment(\.dismiss) private var dismiss

  func body(content: Content) -> some View {
    content
      .safeAreaInset(edge: .top, spacing: 0) {
        // Where the text is too large for one row, where this is goes below the way back:
        // neither breaks within a word.
        ViewThatFits(in: .horizontal) {
          HStack(spacing: 8) {
            way.fixedSize()
            Spacer(minLength: 0)
            title.fixedSize()
          }
          VStack(alignment: .leading, spacing: 4) {
            way
            title.fixedSize(horizontal: false, vertical: true)
          }
          .frame(maxWidth: .infinity, alignment: .leading)
        }
        .clearOfWindowControls()
        .padding(.horizontal, 24)
        .padding(.vertical, 4)
        .foregroundStyle(Colors.text.color)
        .background(Colors.background.color)
      }
      .background(Colors.background.color.ignoresSafeArea())
      .toolbar(.hidden, for: .navigationBar)
      .backSwipe()
  }

  private var way: some View {
    TopButton(title: back, symbol: "chevron.left") { dismiss() }
  }

  private var title: some View {
    here
      .inter(17, .semibold, .headline)
      .accessibilityAddTraits(.isHeader)
      .accessibilityIdentifier("here")
  }
}

extension View {
  /// An iPad shows this app in a window, with the window's controls in its top left corner.
  @ViewBuilder fileprivate func clearOfWindowControls() -> some View {
    if #available(iOS 26.0, *) {
      containerCornerOffset(.leading, sizeToFit: true)
    } else {
      self
    }
  }
}

private struct BackSwipe: UIViewControllerRepresentable {
  func makeUIViewController(context: Context) -> Reader { Reader() }

  func updateUIViewController(_ reader: Reader, context: Context) {}

  final class Reader: UIViewController, UIGestureRecognizerDelegate {
    override func viewDidAppear(_ animated: Bool) {
      super.viewDidAppear(animated)
      navigationController?.interactivePopGestureRecognizer?.delegate = self
    }

    func gestureRecognizerShouldBegin(_ gesture: UIGestureRecognizer) -> Bool {
      // A swipe that begins while a screen still slides stops the stack from answering.
      (navigationController?.viewControllers.count ?? 0) > 1
        && navigationController?.transitionCoordinator == nil
    }
  }
}
