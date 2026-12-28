/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

// Shape and Ring. The rules are worked out by hand on small clips; the cases
// over sample clips come from units.js.

const {shape, ring, strokesOf} = require('./units');

// Input in the clip's own format: times in seconds.
const point = (time, amplitude, emphasis) =>
  emphasis ? {time, amplitude, emphasis: {amplitude: emphasis[0], frequency: emphasis[1]}} : {time, amplitude};
const haptic = (amplitude, frequency) => ({
  version: {major: 1, minor: 0, patch: 0},
  signals: {continuous: {envelopes: {amplitude, frequency: frequency.map(([time, f]) => ({time, frequency: f}))}}},
});
// Output: times in milliseconds.
const out = (lengthMs, amplitude, frequency = [], emphasis = []) => ({lengthMs, amplitude, frequency, emphasis});
const nothing = out(0, []);

const shaped = (name, input, expected, trimAt) => ({
  case: name, haptic: input, ...(trimAt === undefined ? {} : {trimAt}), shape: expected,
});

const ramp = haptic([point(0, 0), point(1, 1), point(2, 0)], [[0, 0], [2, 1]]);
const click = haptic([point(0, 0.5), point(0.5, 0.5), point(1, 1, [1, 0.4]), point(2, 1)], []);

// A clip with an impossible time is empty; a value outside 0 to 1 is limited.
const level = (...times) => times.map((time) => point(time, 0.5));
const impossible = [
  shaped('a time of 1e17 s is empty', haptic(level(0, 1e17), []), nothing),
  shaped('a time above 3600 s is empty', haptic(level(0, 3600.001), []), nothing),
  shaped('3600 s is still a clip', haptic(level(0, 3600), []), out(3600000, [[0, 0.5], [3600000, 0.5]])),
  shaped('an amplitude time that goes back is empty', haptic(level(0, 2, 1), []), nothing),
  shaped('a negative time is empty', haptic(level(-1, 1), []), nothing),
  shaped('a frequency time that goes back is empty', haptic(level(0, 1), [[1, 0.5], [0.5, 0.5]]), nothing),
  shaped('equal times are a step', haptic([point(0, 0), point(1, 0), point(1, 1), point(2, 1)], []),
    out(2000, [[0, 0], [1000, 0], [1000, 1], [2000, 1]])),
  shaped('a frequency of 1e30 is 1, a negative one 0', haptic(level(0, 1), [[0, 1e30], [1, -0.2]]),
    out(1000, [[0, 0.5], [1000, 0.5]], [[0, 1], [1000, 0]])),
  shaped('an amplitude and an emphasis outside 0 to 1 are limited',
    haptic([point(0, 1.5, [2, -1]), point(1, -0.5, [-1, 2])], []),
    out(1000, [[0, 1], [1000, 0]], [], [[0, 1, 0], [1000, 0, 1]])),
  shaped('values are limited before the trim', haptic([point(0, 0), point(2, 2)], []),
    out(1000, [[0, 0], [1000, 0.5]]), 1),
];

const shapeRules = [
  shaped('50 ms with an emphasis', haptic([point(0, 0.8, [0.9, 0.5]), point(0.05, 0.2)], [[0, 0.5], [0.05, 0.5]]),
    out(50, [[0, 0.8], [50, 0.2]], [[0, 0.5], [50, 0.5]], [[0, 0.9, 0.5]])),
  shaped('the length is rounded to the nearest ms', haptic([point(0, 0.8), point(0.0506, 0.2)], []),
    out(51, [[0, 0.8], [50.6, 0.2]])),
  shaped('30 s', haptic([point(0, 0), point(15, 1), point(30, 0)], [[0, 0.2], [30, 0.8]]),
    out(30000, [[0, 0], [15000, 1], [30000, 0]], [[0, 0.2], [30000, 0.8]])),
  shaped('45 s', haptic([point(0, 0.5), point(31, 1), point(45, 0.5)], []),
    out(45000, [[0, 0.5], [31000, 1], [45000, 0.5]])),
  shaped('no points is empty', haptic([], []), nothing),
  shaped('a single point at 0 is empty', haptic([point(0, 0)], [[0, 0.5]]), nothing),
  shaped('a single point after 0 takes no time and is empty', haptic([point(1, 0.5)], [[0, 0.5]]), nothing),
  shaped('points that all share one time are empty', haptic([point(1, 0), point(1, 0.5)], []), nothing),
  shaped('a trim that leaves one point is empty', haptic([point(1, 0.5), point(2, 0.5)], []), nothing, 0.5),
  shaped('no frequency envelope', haptic([point(0, 1), point(0.5, 0)], []), out(500, [[0, 1], [500, 0]])),
  shaped('a trim between two points', ramp,
    out(1500, [[0, 0], [1000, 1], [1500, 0.5]], [[0, 0], [1500, 0.75]]), 1.5),
  shaped('a trim before the first frequency point keeps its value at the trim',
    haptic([point(0, 0.5), point(1, 0.5)], [[0.8, 0.6], [1, 0.6]]),
    out(500, [[0, 0.5], [500, 0.5]], [[500, 0.6]]), 0.5),
  shaped('a trim cuts off an emphasis', click, out(750, [[0, 0.5], [500, 0.5], [750, 0.75]]), 0.75),
  shaped('a trim on a point keeps it and its emphasis', click,
    out(1000, [[0, 0.5], [500, 0.5], [1000, 1]], [], [[1000, 1, 0.4]]), 1),
  shaped('a trim of 0 is no trim', ramp,
    out(2000, [[0, 0], [1000, 1], [2000, 0]], [[0, 0], [2000, 1]]), 0),
  shaped('a trim past the end changes nothing', ramp,
    out(2000, [[0, 0], [1000, 1], [2000, 0]], [[0, 0], [2000, 1]]), 3),
];

// bars: [count, [height, hue, lit]] or [count, null] for "after the end"
const runs = (...parts) => parts.flatMap(([count, bar]) => Array.from({length: count}, () => bar));
const flat = (lengthMs, height = 0.5, frequency = 0.6, emphasis = []) =>
  out(lengthMs, [[0, height], [lengthMs, height]], frequency === null ? [] : [[0, frequency], [lengthMs, frequency]], emphasis);
const dark = [0.5, 3, false];
const lit = [0.5, 3, true];
// `strokes` follows from the bars, except where a case is about the strokes themselves.
const drawn = (name, input, mode, elapsedMs, bars, dots = [], strokes = strokesOf(runs(...bars))) => ({
  case: name, shape: input, mode, elapsedMs, bars: runs(...bars), dots, strokes,
});

// steps of 200 ms through the six colours
const colours = [0.05, 0.25, 0.4, 0.55, 0.75, 1].flatMap((f, i) => [[200 * i, f], [200 * (i + 1), f]]);

const ringLengths = [
  drawn('empty', nothing, 'oneshot', null, [[72, null]]),
  drawn('empty while asked to play', nothing, 'loop', 100, [[72, null]]),
  drawn('5 ms is still one bar', flat(5), 'oneshot', null, [[1, dark], [71, null]]),
  drawn('50 ms is 4 bars of a turn of one second', flat(50), 'oneshot', null, [[4, dark], [68, null]]),
  drawn('Hold draws like One-shot', flat(50), 'hold', null, [[4, dark], [68, null]]),
  drawn('Scroll draws like One-shot', flat(50), 'scroll', null, [[4, dark], [68, null]]),
  drawn('500 ms is half a turn', flat(500), 'oneshot', null, [[36, dark], [36, null]]),
  drawn('999 ms rounds to a full turn', flat(999), 'oneshot', null, [[72, dark]]),
  drawn('1 s is a full turn', flat(1000), 'oneshot', null, [[72, dark]]),
  drawn('30 s is a full turn', flat(30000), 'oneshot', null, [[72, dark]]),
  drawn('45 s is a full turn', flat(45000), 'oneshot', null, [[72, dark]]),
  drawn('in Loop 50 ms is a full turn', flat(50), 'loop', null, [[72, dark]]),
];

const ringBars = [
  drawn('each bar shows its strongest moment',
    out(1440, [[0, 0], [20, 0], [30, 1], [40, 0], [1440, 0]], [[0, 0.9], [1440, 0.9]]),
    'oneshot', null, [[1, [0, 5, false]], [1, [1, 5, false]], [70, [0, 5, false]]]),
  {
    case: 'a rising line: the height is the value at the end of the bar',
    shape: out(7200, [[0, 0], [7200, 1]], [[0, 0.6], [7200, 0.6]]),
    mode: 'oneshot',
    elapsedMs: null,
    bars: Array.from({length: 72}, (_, i) => [(i + 1) / 72, 3, false]),
    dots: [],
    strokes: strokesOf(Array.from({length: 72}, (_, i) => [(i + 1) / 72, 3, false])),
  },
  drawn('the hue is the frequency at the centre of the bar, 0 to 5',
    out(1200, [[0, 0.5], [1200, 0.5]], colours), 'oneshot', null,
    [0, 1, 2, 3, 4, 5].map((hue) => [12, [0.5, hue, false]])),
  drawn('without a frequency envelope the hue is 0', flat(1000, 0.5, null), 'oneshot', null,
    [[72, [0.5, 0, false]]]),
  drawn('at most one dot in three bars, the strongest, the earlier on a tie',
    flat(1440, 0.5, 0.6, [[5, 0.4, 0], [45, 0.9, 0], [65, 0.7, 0], [110, 0.7, 0], [125, 0.1, 0], [1440, 0.5, 0]]),
    'oneshot', null, [[72, dark]], [[2, 0.9], [3, 0.7], [6, 0.1], [71, 0.5]]),
  drawn('an emphasis at the end of a short clip sits on its last bar', flat(500, 0.5, 0.6, [[500, 1, 0]]),
    'oneshot', null, [[36, dark], [36, null]], [[35, 1]]),
];

// A clip of 72 ms in Loop has a bar for each ms, which includes the values at both its ends.
const step = out(72, [[0, 0], [2, 0], [2, 0.5], [3, 0.5], [3, 0], [72, 0]], [[0, 0.05], [1, 0.05], [1, 0.9], [72, 0.9]]);
const silentBars = [
  drawn('a silent first bar gives a stroke of two neither its height nor its hue', step, 'loop', null,
    [[1, [0, 0, false]], [3, [0.5, 5, false]], [68, [0, 5, false]]], [],
    {1: runs([1, null], [3, [0.5, 5]], [68, null]), 2: runs([2, [0.5, 5]], [34, null])}),
  drawn('0.0002 is silent', flat(50, 0.0002), 'oneshot', null, [[4, [0.0002, 3, false]], [68, null]], [],
    {1: runs([72, null]), 2: runs([36, null])}),
  // 1/255 has no end as a decimal; this is it as the case files round it.
  drawn('1/255 is not silent', flat(50, 1 / 255), 'oneshot', null, [[4, [1 / 255, 3, false]], [68, null]], [],
    {1: runs([4, [1 / 255, 3]], [68, null]), 2: runs([2, [1 / 255, 3]], [34, null])}),
];

const ringLit = [
  drawn('the bars passed are lit', flat(7200), 'oneshot', 250, [[3, lit], [69, dark]]),
  drawn('a bar is lit as the playhead reaches it', flat(7200), 'oneshot', 200, [[3, lit], [69, dark]]),
  drawn('all lit just before the end', flat(7200), 'oneshot', 7199, [[72, lit]]),
  drawn('at the end only the last 300 ms stay lit', flat(7200), 'oneshot', 7200, [[70, dark], [2, lit]]),
  drawn('after the end a bar stays lit until 300 ms have passed', flat(7200), 'oneshot', 7300,
    [[71, dark], [1, lit]]),
  drawn('long after the end nothing is lit', flat(7200), 'oneshot', 7400, [[72, dark]]),
  drawn('50 ms: the first bar at once', flat(50), 'oneshot', 0, [[1, lit], [3, dark], [68, null]]),
  drawn('50 ms stays lit after it is over', flat(50), 'oneshot', 299, [[4, lit], [68, null]]),
  drawn('50 ms: each bar 300 ms from when it was passed', flat(50), 'oneshot', 300,
    [[1, dark], [3, lit], [68, null]]),
  drawn('50 ms: dark again', flat(50), 'oneshot', 340, [[4, dark], [68, null]]),
  drawn('Loop, first turn', flat(1440), 'loop', 50, [[3, lit], [69, dark]]),
  drawn('Loop, second turn: this turn, and the last 300 ms of the one before', flat(1440), 'loop', 1490,
    [[3, lit], [57, dark], [12, lit]]),
  drawn('Loop of 50 ms: everything stays lit', flat(50), 'loop', 1000, [[72, lit]]),
];

// Over sample clips, computed by units.js.
function sampled(read) {
  const kick = shape(read('kick').haptic);
  const rain = shape(read('rain').haptic);
  const from = (name, input, mode, elapsedMs) => ({
    case: name, shape: input, mode, elapsedMs, ...ring(input, mode, elapsedMs),
  });
  return {
    Shape: [
      shaped('the Kick demo', read('kick').haptic, kick),
      shaped('the Rain demo trimmed at 2 s', read('rain').haptic, shape(read('rain').haptic, 2), 2),
    ],
    Ring: [
      from('the Kick demo', kick, 'oneshot', null),
      from('the Rain demo, half played', rain, 'oneshot', 2000),
      from('the Snow step demo in Loop', shape(read('snow_step').haptic), 'loop', 600),
    ],
  };
}

module.exports = (read) => {
  const real = sampled(read);
  return {
    Shape: [...shapeRules, ...impossible, ...real.Shape],
    Ring: [...ringLengths, ...ringBars, ...silentBars, ...ringLit, ...real.Ring],
  };
};
