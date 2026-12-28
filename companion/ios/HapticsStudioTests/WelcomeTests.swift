/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import Foundation
import Testing

@testable import HapticsStudio

struct WelcomeTests {
  private let defaults = UserDefaults(suiteName: "welcome-\(UUID().uuidString)")!

  @Test func theFirstScreenIsShownOnceAndNeverAgain() {
    let welcome = Welcome(defaults)
    #expect(welcome.screen == .feel)
    #expect(Welcome(defaults).screen == .feel, "not left yet")
    welcome.next()
    #expect(welcome.screen == .choose)
    #expect(Welcome(defaults).screen == nil)
    welcome.done()
    #expect(welcome.screen == nil && Welcome(defaults).screen == nil)
  }

  @Test func theButtonSaysContinueOnceTheClipWasFelt() {
    let welcome = Welcome(defaults)
    #expect(!welcome.isFelt)
    welcome.press()
    #expect(welcome.isFelt && welcome.screen == .feel)
  }

  @Test func aPairedPhoneHasNoChoiceBetweenItsComputerAndTheDemos() {
    let welcome = Welcome(defaults)
    welcome.again()
    welcome.next(isPaired: true)
    #expect(welcome.screen == nil && Welcome(defaults).screen == nil)
  }
}
