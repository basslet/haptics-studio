/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/// The screens behind Learn.
enum LearnRoute: Hashable {
  case step(Lesson, Int)
  case makeYourOwn
}

/// The screens behind Settings.
enum SettingsRoute: Hashable {
  case phone, licences
  case licence(Licence)
}
