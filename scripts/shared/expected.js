/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

// Every case of companion/shared/expected/, one list per unit.

const {PlayLogic} = require('./cases_play');
const draw = require('./cases_draw');
const simpler = require('./cases_simpler');
const {Dial, Length, Age} = require('./cases_text');

// `read` loads a clip the script has written.
const expected = (read) => ({
  ...draw(read),
  Dial,
  PlayLogic,
  Simpler: simpler(read),
  Length,
  Age,
});

module.exports = {expected};
