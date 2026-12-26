/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import SwiftUI

/// The words of every state. Each switch names all cases, so that a state added later does not
/// compile without its words.
extension ConnectionState {
  /// The line of the connection panel and of Settings.
  var words: LocalizedStringResource {
    switch self {
    case .idle, .disconnected: "Not connected"
    case .looking: "Looking for computers"
    case .connecting: "Connecting"
    case .codeAsked: "The computer asks for its code."
    case .codeWrong: "That code is not right."
    case .connected: "Connected"
    case .older: "Connected. Update the app on your computer."
    case .lost: "Connection lost. Trying again."
    case .refused: "Network access is off."
    case .unreachable: "No answer. Is Haptics Studio open on the computer?"
    }
  }
}

extension Desktop {
  /// The line of the connection panel and of Settings.
  var words: LocalizedStringResource {
    // A computer whose clips were never here was not lost.
    if case .lost(let computer) = state, project == nil {
      return ConnectionState.unreachable(computer).words
    }
    return state.words
  }
}

extension Desk.Note {
  /// The line above the clip on Play.
  var words: LocalizedStringResource {
    switch self {
    case .lost: "Connection lost. Clips still play."
    case .unreached: "No answer from the computer. Trying again."
    case .refused: "Network access is off."
    case .code: "The computer asks for its code."
    case .older: "Update the app on your computer."
    case .noProject: "Open a project on the computer to feel its clips."
    }
  }
}

extension ConnectModel.Problem {
  var words: LocalizedStringResource {
    switch self {
    case .typed(.empty): "Type the address of your computer."
    case .typed(.port): "The number after the colon is from 1 to 65535."
    case .typed(.ipv4): "That needs four numbers from 0 to 255, such as 192.168.1.20."
    case .typed(.form): "Type only a name or an address, without spaces or http://."
    case .typed(.domain): "Of names with dots, only those ending in .local work."
    case .unanswered: "Nothing answered there. Is Haptics Studio open on the computer?"
    }
  }
}
