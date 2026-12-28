/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

// Dial, lengths and ages, written by hand from the design.

// Degrees clockwise from 3 o'clock; step 3 is at the bottom. 0 is not drawn, 1 drawn, 2 bright.
const dial = (name, gripDeg, turned, grip, steps) => ({
  case: name, gripDeg, turned, grip, steps, arrows: !turned,
});
const Dial = [
  dial('before the first turn: arrows, and no steps where they are', 90, false, 90,
    [1, 1, 0, 0, 0, 1, 1, 1, 1, 1, 1, 1]),
  dial('turned: the steps near the grip are bright', 90, true, 90, [1, 2, 2, 2, 2, 2, 1, 1, 1, 1, 1, 1]),
  dial('the grip at 0 degrees', 0, true, 0, [2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 2, 2]),
  dial('the grip back across 0 degrees', 350, true, 350, [2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 2, 2]),
  dial('an angle below 0', -10, true, 350, [2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 2, 2]),
  dial('the grip on across 0 degrees', 370, true, 10, [2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 2]),
  dial('a step 39 degrees from the grip is not drawn before the first turn', 39, false, 39,
    [0, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1]),
  dial('a step 40 degrees from the grip is not drawn before the first turn', 40, false, 40,
    [0, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1]),
  dial('a step 41 degrees from the grip is drawn before the first turn', 41, false, 41,
    [1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1]),
  dial('a step 61 degrees from the grip is bright', 61, true, 61, [2, 2, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1]),
  dial('a step 62 degrees from the grip is not bright', 62, true, 62, [1, 2, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1]),
  dial('a step 63 degrees from the grip is not bright', 63, true, 63, [1, 2, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1]),
  dial('not turned, at 0 degrees', 0, false, 0, [0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0]),
];

const length = (name, lengthMs, elapsedMs, text, listText = text) => ({
  case: name, lengthMs, elapsedMs, text, listText,
});
const Length = [
  length('empty', 0, null, 'no haptics yet', 'Empty'),
  length('50 ms', 50, null, '50 ms'),
  length('785 ms', 785, null, '785 ms'),
  length('999 ms', 999, null, '999 ms'),
  length('1 s', 1000, null, '1.0 s'),
  length('2510 ms', 2510, null, '2.5 s'),
  length('half a tenth rounds up', 1950, null, '2.0 s'),
  length('30 s', 30000, null, '30.0 s'),
  length('10 minutes', 600000, null, '600.0 s'),
  length('playing', 30000, 12400, '12.4 of 30.0 s', '30.0 s'),
  length('playing, rounded down', 30000, 12449, '12.4 of 30.0 s', '30.0 s'),
  length('playing, rounded up', 30000, 12450, '12.5 of 30.0 s', '30.0 s'),
  length('playing, at the start', 30000, 0, '0.0 of 30.0 s', '30.0 s'),
  length('playing under 1 s', 785, 300, '785 ms'),
  length('the sound plays on after the haptics', 1000, 1800, '1.0 of 1.0 s', '1.0 s'),
];

const age = (seconds, text, spoken) => ({case: `${seconds} seconds`, seconds, text, spoken});
const Age = [
  age(0, 'just now', 'just now'),
  age(1, 'just now', 'just now'),
  age(2, '2 s ago', '2 seconds ago'),
  age(4, '4 s ago', '4 seconds ago'),
  age(59, '59 s ago', '59 seconds ago'),
  age(60, '>1 min ago', 'more than 1 minute ago'),
  age(120, '>2 min ago', 'more than 2 minutes ago'),
  age(3599, '>59 min ago', 'more than 59 minutes ago'),
  age(3600, '>1 h ago', 'more than 1 hour ago'),
  age(10800, '>3 h ago', 'more than 3 hours ago'),
  age(86399, '>23 h ago', 'more than 23 hours ago'),
  age(86400, '>1 day ago', 'more than 1 day ago'),
  age(172800, '>2 days ago', 'more than 2 days ago'),
  age(604800, '>1 week ago', 'more than 1 week ago'),
  age(1209600, '>2 weeks ago', 'more than 2 weeks ago'),
  age(2591999, '>4 weeks ago', 'more than 4 weeks ago'),
  age(2592000, '>1 month ago', 'more than 1 month ago'),
  age(5184000, '>2 months ago', 'more than 2 months ago'),
];

module.exports = {Dial, Length, Age};
