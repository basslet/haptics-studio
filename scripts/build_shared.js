/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

// Writes companion/shared/: the clips both apps ship and the results both must
// produce. Same input, same bytes. Run: yarn shared:build

const fs = require('fs');
const path = require('path');
const {shape} = require('./shared/units');
const {expected} = require('./shared/expected');

const ROOT = path.join(__dirname, '..');
const SAMPLES = path.join(ROOT, 'main', 'samples');
const BASICS = '[tutorial]The_Basics_of_Haptic_Design';
const TIPS = '[tutorial]Design_Tips_for_Audio';

// [id, name, sample project, clip name in it]
const DEMOS = [
  ['kick', 'Kick', 'Impacts', 'kick'],
  ['switch', 'Switch', 'Objects', 'switch_on'],
  ['snow_step', 'Snow step', 'Footsteps', 'snow'],
  ['sword_hit', 'Sword hit', 'Weapons', 'sword_hit'],
  ['gear', 'Gear', 'Objects', 'gear'],
  ['mallet', 'Mallet', 'Music', 'mallet'],
  ['rowing', 'Rowing', 'Nature', 'rowing'],
  ['rain', 'Rain', 'Nature', 'rain'],
];
// In no tutorial: low, high, low, high, low for 0.4 s each with 10 ms per change,
// 0.2 s of silence, then from low to high and back in 1.4 s each way, [time in s,
// value] at full strength.
const points = (key, list) => list.map(([time, value]) => ({time, [key]: value}));
const SWEEP = {
  sound: null,
  haptic: {
    version: {major: 1, minor: 0, patch: 0},
    signals: {
      continuous: {
        envelopes: {
          amplitude: points('amplitude', [[0, 1], [2, 1], [2, 0], [2.2, 0], [2.2, 1], [5, 1]]),
          frequency: points('frequency', [
            [0, 0], [0.4, 0], [0.41, 1], [0.8, 1], [0.81, 0], [1.2, 0], [1.21, 1], [1.6, 1],
            [1.61, 0], [2, 0], [2.2, 0], [3.6, 1], [5, 0],
          ]),
        },
      },
    },
  },
};
// the lessons that follow the desktop's tutorials; they also use the Kick demo
const LESSONS = [
  ['strong', 'Strong', BASICS, 'Strong Amplitude'],
  ['subtle', 'Subtle', BASICS, 'Subtle Amplitude'],
  ['constant', 'Constant', BASICS, 'Strong Amplitude'],
  ['changing', 'Changing', BASICS, 'Simple Modulation'],
  ['low', 'Low', BASICS, 'Low Frequency'],
  ['high', 'High', BASICS, 'High Frequency'],
  ['sweep', 'Sweep', SWEEP, null],
  ['three_clicks', 'Three clicks', BASICS, 'Shape'],
  ['button', 'Button', TIPS, 'ui_select'],
  ['snow', 'Snow', TIPS, 'snow'],
  ['box', 'Box', TIPS, 'box_open'],
  ['oar', 'Oar', TIPS, 'rowing'],
];

// Six decimals and sorted keys, so that the bytes do not depend on the machine.
function stable(value) {
  if (Array.isArray(value)) return value.map(stable);
  if (typeof value === 'number') return Math.round(value * 1e6) / 1e6;
  if (value === null || typeof value !== 'object') return value;
  return Object.fromEntries(Object.keys(value).sort().map((k) => [k, stable(value[k])]));
}

function sample(project, clipName) {
  const dir = path.join(SAMPLES, project);
  const file = fs.readdirSync(dir).find((f) => f.endsWith('.hasp'));
  const {clips} = JSON.parse(fs.readFileSync(path.join(dir, file), 'utf8'));
  const found = Object.values(clips).filter((c) => c.name === clipName);
  if (found.length !== 1) throw new Error(`${project}: ${found.length} clips named ${clipName}`);
  // the tutorials give a clip without sound a silent file
  const audio = found[0].audioAsset?.path;
  return {
    haptic: {version: found[0].haptic.version, signals: found[0].haptic.signals},
    sound: audio && audio !== 'Silence.wav' ? path.join(dir, audio) : null,
  };
}

function waveform(sdk, haptic) {
  const wave = sdk.renderHapticDataToWaveform(haptic, sdk.defaultWaveformRenderSettings());
  return {amplitudes: wave.amplitudes, timings: wave.timings_ms};
}

function writeClips(dir, sdk) {
  const sounds = []; // [name, bytes], so that one sound is shipped once
  const all = [
    ...DEMOS.map((c) => [...c, 'demo']),
    ...LESSONS.map((c) => [...c, 'lesson']),
  ];
  const clips = all.map(([id, name, project, clipName, use]) => {
    // a sample project's name, or the clip itself
    const {haptic, sound} = typeof project === 'string' ? sample(project, clipName) : project;
    let soundName = null;
    if (sound) {
      const bytes = fs.readFileSync(sound);
      const known = sounds.find(([, other]) => other.equals(bytes));
      soundName = known ? known[0] : `${id}.wav`;
      if (!known) {
        sounds.push([soundName, bytes]);
        fs.writeFileSync(path.join(dir, soundName), bytes);
      }
    }
    const clip = {
      name,
      lengthMs: shape(haptic).lengthMs,
      sound: soundName,
      haptic,
    };
    fs.writeFileSync(path.join(dir, `${id}.json`), `${JSON.stringify(stable(clip))}\n`);
    return {id, name, use, file: `${id}.json`, sound: soundName};
  });
  fs.writeFileSync(path.join(dir, 'index.json'), `${JSON.stringify({clips}, null, 2)}\n`);
  // the samples' own licence asks for its text wherever they go
  fs.copyFileSync(path.join(SAMPLES, 'LICENSE.txt'), path.join(dir, 'LICENSE.txt'));
}

// The desktop's rendering of each clip, which an app that renders by itself must match.
function ahap(sdk, read) {
  return read('index').clips.map(({id, name}) => {
    const {continuous, transients} = sdk.hapticDataToSplitAhap(read(id).haptic);
    return stable({
      case: name,
      clip: id,
      ahap: {continuous: JSON.parse(continuous), transients: transients ? JSON.parse(transients) : null},
    });
  });
}

// The same for Android. The desktop's envelope leaves emphasis out, so an app compares it with its
// own envelope of the clip without.
function vibration(sdk, read) {
  return read('index').clips.map(({id, name}) => {
    const {haptic} = read(id);
    const wave = sdk.renderHapticDataToWaveform(haptic, sdk.defaultWaveformRenderSettings());
    const {control_points} = sdk.renderHapticDataToPwle(haptic, sdk.defaultPwleRenderSettings());
    return stable({
      case: name,
      clip: id,
      waveform: {amplitudes: wave.amplitudes, timings: wave.timings_ms},
      envelope: {control_points},
    });
  });
}

// One case to a line, so that a changed rule reads well in a diff.
function writeExpected(dir, clipsDir, sdk) {
  const read = (id) => JSON.parse(fs.readFileSync(path.join(clipsDir, `${id}.json`), 'utf8'));
  const rendered = {Ahap: ahap(sdk, read), Vibration: vibration(sdk, read)};
  for (const [name, cases] of Object.entries({...expected(read), ...rendered})) {
    const lines = cases.map((c) => JSON.stringify({unit: name, ...c}));
    fs.writeFileSync(path.join(dir, `${name}.json`), `[\n${lines.join(',\n')}\n]\n`);
  }
}

function build(out, sdk) {
  const [clips, results] = ['clips', 'expected'].map((folder) => {
    const dir = path.join(out, folder);
    fs.rmSync(dir, {recursive: true, force: true});
    fs.mkdirSync(dir, {recursive: true});
    return dir;
  });
  writeClips(clips, sdk);
  writeExpected(results, clips, sdk);
}

module.exports = {build};

if (require.main === module) {
  const platform = process.platform === 'win32' ? 'win' : 'mac';
  const sdk = require(path.join(ROOT, 'native', 'bin', platform, 'development', 'HapticsSDK.node'));
  build(path.join(ROOT, 'companion', 'shared'), sdk);
}
