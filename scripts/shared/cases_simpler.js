/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

// Simpler: the four settings, the vibration methods and the three phones, by
// hand on small inputs; the cases over sample clips come from the reference.

const {shape, simplerShape} = require('./units');
const {simplerAhap, simplerWaveform} = require('./rendered');

const settings = (changes = {}) => ({
  method: null, fixedStrength: false, fixedFrequency: false, emphasis: true, range: [0, 100], ...changes,
});

// "Starts as" in the design: the ahap column is what plays AHAP, the other what plays a waveform.
const PRESETS = [
  ['mid-range', 'ahap', settings({range: [25, 75]})],
  ['budget', 'ahap', settings({fixedFrequency: true, emphasis: false})],
  ['old', 'ahap', settings({fixedStrength: true, fixedFrequency: true, emphasis: false})],
  ['mid-range', 'waveform', settings({method: 'envelope', range: [25, 75]})],
  ['budget', 'waveform', settings({method: 'waveform', emphasis: false})],
  ['old', 'waveform', settings({method: 'onoff', emphasis: false})],
];
const preset = (phone, column) => PRESETS.find((p) => p[0] === phone && p[1] === column)[2];

const out = (amplitude, frequency = [], emphasis = []) => ({lengthMs: 1000, amplitude, frequency, emphasis});
const steady = [[0, 0.5], [1000, 0.5]];
const rich = out(steady, [[0, 0], [1000, 1]], [[100, 0.8, 0.9], [900, 0.6, 0.1]]);
const ranged = [[0, 0.25], [250, 0.25], [750, 0.75], [1000, 0.75]];
const clamped = [[100, 0.8, 0.75], [900, 0.6, 0.25]];
const middle = [[0, 0.5], [1000, 0.5]];
const middled = [[100, 0.8, 0.5], [900, 0.6, 0.5]];

const onShape = (name, input, set, output) => ({case: name, kind: 'shape', settings: set, input, output});

const shapeRules = [
  onShape('nothing set changes nothing', rich, settings(), rich),
  onShape('full or nothing: a step where the line reaches 2 %', out([[0, 0], [1000, 0.1]]),
    settings({fixedStrength: true}), out([[0, 0], [200, 0], [200, 1], [1000, 1]])),
  onShape('full or nothing: a falling line', out([[0, 0.1], [1000, 0]]),
    settings({fixedStrength: true}), out([[0, 1], [800, 1], [800, 0], [1000, 0]])),
  onShape('full or nothing: a line that leaves 2 % downwards steps at once', out([[0, 0.02], [1000, 0]]),
    settings({fixedStrength: true}), out([[0, 1], [0, 0], [1000, 0]])),
  onShape('2 % is full', out([[0, 0.02], [1000, 0.02]]), settings({fixedStrength: true}), out([[0, 1], [1000, 1]])),
  onShape('under 2 % is nothing', out([[0, 0.019], [1000, 0.019]]),
    settings({fixedStrength: true}), out([[0, 0], [1000, 0]])),
  onShape('full strength for emphasis too, and none under 2 %', out(steady, [], [[0, 0.5, 0.5], [500, 0.01, 0.5]]),
    settings({fixedStrength: true}), out([[0, 1], [1000, 1]], [], [[0, 1, 0.5]])),
  onShape('fixed frequency is the middle of the range', rich,
    settings({fixedFrequency: true}), out(steady, middle, middled)),
  onShape('fixed frequency in a narrow range', rich, settings({fixedFrequency: true, range: [20, 40]}),
    out(steady, [[0, 0.3], [1000, 0.3]], [[100, 0.8, 0.3], [900, 0.6, 0.3]])),
  onShape('emphasis off', rich, settings({emphasis: false}), out(steady, [[0, 0], [1000, 1]])),
  onShape('an amplitude without fixed strength keeps every point',
    out([[0, 0.5], [500, 0.5], [500, 0.5], [1000, 0.5]], middle), settings({range: [25, 75]}),
    out([[0, 0.5], [500, 0.5], [500, 0.5], [1000, 0.5]], middle)),
  onShape('a range adds a point where the line crosses a limit', rich, settings({range: [25, 75]}),
    out(steady, ranged, clamped)),
  onShape('a range over a falling line', out(steady, [[0, 1], [1000, 0]]), settings({range: [25, 75]}),
    out(steady, [[0, 0.75], [250, 0.75], [750, 0.25], [1000, 0.25]])),
  onShape('a point on a limit adds no other', out(steady, [[0, 0.25], [1000, 0.5]]), settings({range: [25, 75]}),
    out(steady, [[0, 0.25], [1000, 0.5]])),
  onShape('no frequency envelope in a range that leaves out 0', out(steady), settings({range: [25, 75]}),
    out(steady, [[0, 0.25], [1000, 0.25]])),
  onShape('an envelope plays no emphasis', rich, settings({method: 'envelope', range: [25, 75]}),
    out(steady, ranged)),
  onShape('a waveform has no frequency', rich, settings({method: 'waveform', range: [25, 75]}),
    out(steady, middle, middled)),
  onShape('on/off has neither frequency nor strength', rich, settings({method: 'onoff'}),
    out([[0, 1], [1000, 1]], middle, [[100, 1, 0.5], [900, 1, 0.5]])),
];

// AHAP strength and sharpness are square roots, so 25 % is 0.5 and 75 % is 0.866025.
const curve = (ParameterID, points) => ({
  ParameterCurve: {
    ParameterCurveControlPoints: points.map(([Time, ParameterValue]) => ({ParameterValue, Time})),
    ParameterID,
    Time: 0,
  },
});
const event = (EventType, Time, strength, sharpness, more = {}) => ({
  Event: {
    ...more,
    EventParameters: [
      {ParameterID: 'HapticIntensity', ParameterValue: strength},
      {ParameterID: 'HapticSharpness', ParameterValue: sharpness},
    ],
    EventType,
    Time,
  },
});
const whole = event('HapticContinuous', 0, 1, 0, {EventDuration: 1});
const transient = (time, strength, sharpness) => event('HapticTransient', time, strength, sharpness);
const ahap = (strength, sharpness, transients = []) => ({
  continuous: {
    Pattern: [
      curve('HapticIntensityControl', strength),
      ...(sharpness ? [curve('HapticSharpnessControl', sharpness)] : []),
      whole,
    ],
    Version: 1,
  },
  transients: transients.length ? {Pattern: transients, Version: 1} : null,
});

const strength = [[0, 0.1], [1, 0.5]];
const sharpness = [[0, 0], [1, 1]];
const taps = [transient(0.1, 0.5, 0.9), transient(0.9, 0.1, 0.1)];
const played = ahap(strength, sharpness, taps);

const onAhap = (name, input, set, output) => ({case: name, kind: 'ahap', settings: set, input, output});

const ahapRules = [
  onAhap('AHAP: a range is compared with the squares; a tap sharpness is not a root', played,
    settings({range: [25, 75]}),
    ahap(strength, [[0, 0.5], [0.5, 0.5], [0.866025, 0.866025], [1, 0.866025]],
      [transient(0.1, 0.5, 0.75), transient(0.9, 0.1, 0.25)])),
  onAhap('AHAP: full or nothing steps where the square reaches 2 %', played, settings({fixedStrength: true}),
    ahap([[0, 0], [0.103553, 0], [0.103553, 1], [1, 1]], sharpness, [transient(0.1, 1, 0.9)])),
  onAhap('AHAP: fixed frequency is the middle', played, settings({fixedFrequency: true}),
    ahap(strength, [[0, 0.707107], [1, 0.707107]], [transient(0.1, 0.5, 0.5), transient(0.9, 0.1, 0.5)])),
  onAhap('AHAP: emphasis off drops the taps', played, settings({emphasis: false}), ahap(strength, sharpness)),
  onAhap('AHAP: a range gives a clip without sharpness curve one', ahap(strength), settings({range: [25, 75]}),
    ahap(strength, [[0, 0.5], [1, 0.5]])),
];

const wave = (amplitudes) => ({amplitudes, timings: [10, 10, 10, 10, 10]});
const onWave = (name, set, output) => ({
  case: name, kind: 'waveform', settings: set, input: wave([0, 5, 6, 128, 255]), output: wave(output),
});

const waveRules = [
  onWave('waveform: nothing set changes nothing', settings({method: 'waveform'}), [0, 5, 6, 128, 255]),
  onWave('waveform: on/off is full or nothing at 2 %', settings({method: 'onoff'}), [0, 0, 255, 255, 255]),
];

// The handles of the range stay 10 % apart and do not cross.
const moved = (name, range, end, to, output) => ({case: name, kind: 'range', range, end, to, output});
const rangeRules = [
  moved('the low end moves', [25, 75], 'low', 10, [10, 75]),
  moved('the low end stops 10 % below the high end', [25, 75], 'low', 90, [65, 75]),
  moved('the high end stops 10 % above the low end', [25, 75], 'high', 0, [25, 35]),
];

function sampled(read) {
  const ofShape = (name, id, phone, column) => {
    const set = preset(phone, column);
    const input = shape(read(id).haptic);
    return onShape(name, input, set, simplerShape(input, set));
  };
  const rain = read('rain');
  const kick = read('kick');
  const budget = preset('budget', 'ahap');
  const old = preset('old', 'waveform');
  return [
    ofShape('Kick like a mid-range phone', 'kick', 'mid-range', 'ahap'),
    ofShape('Kick like a mid-range phone with envelopes', 'kick', 'mid-range', 'waveform'),
    ofShape('Rain like a budget phone', 'rain', 'budget', 'waveform'),
    ofShape('Rain like an old phone', 'rain', 'old', 'ahap'),
    onAhap('Kick, rendered without emphasis, like a budget phone', kick.withoutEmphasis.ahap, budget,
      simplerAhap(kick.withoutEmphasis.ahap, budget)),
    {case: 'Rain, rendered without emphasis, like an old phone', kind: 'waveform', settings: old,
      input: rain.withoutEmphasis.waveform, output: simplerWaveform(rain.withoutEmphasis.waveform, old)},
  ];
}

module.exports = (read) => [
  ...PRESETS.map(([phone, column, set]) => ({
    case: `${phone} starts so where ${column} plays`, kind: 'preset', phone, column, settings: set,
  })),
  ...shapeRules,
  ...ahapRules,
  ...waveRules,
  ...rangeRules,
  ...sampled(read),
];
