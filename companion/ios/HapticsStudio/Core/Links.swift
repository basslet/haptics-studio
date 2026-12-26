/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation

/// The pages the app opens in the browser.
nonisolated enum Links {
  static let source = URL(string: "https://github.com/basslet/haptics-studio")!
  static let download = source.appending(path: "releases")
  static let report = source.appending(path: "issues/new")
}
