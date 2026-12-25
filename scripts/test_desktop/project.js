/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

// The project the test desktop opens: one clip for each case a phone app has to handle

const fs = require('fs');
const path = require('path');

const RATE = 8000;

/** A mono 16 bit tone */
function writeWav(file, seconds) {
  const samples = Math.round(seconds * RATE);
  const wav = Buffer.alloc(44 + samples * 2);
  wav.write('RIFF', 0);
  wav.writeUInt32LE(36 + samples * 2, 4);
  wav.write('WAVEfmt ', 8);
  wav.writeUInt32LE(16, 16);
  wav.writeUInt16LE(1, 20); // PCM
  wav.writeUInt16LE(1, 22); // one channel
  wav.writeUInt32LE(RATE, 24);
  wav.writeUInt32LE(RATE * 2, 28);
  wav.writeUInt16LE(2, 32);
  wav.writeUInt16LE(16, 34);
  wav.write('data', 36);
  wav.writeUInt32LE(samples * 2, 40);
  for (let i = 0; i < samples; i += 1) {
    wav.writeInt16LE(
      Math.round(8000 * Math.sin((2 * Math.PI * 440 * i) / RATE)),
      44 + i * 2,
    );
  }
  fs.writeFileSync(file, wav);
}

/** A rise and fall with one emphasis in the first half */
function haptic(seconds) {
  const at = (share, value) => ({time: seconds * share, ...value});
  return {
    version: {major: 1, minor: 0, patch: 0},
    signals: {
      continuous: {
        envelopes: {
          amplitude: [
            at(0, {amplitude: 0.2}),
            at(0.25, {
              amplitude: 0.6,
              emphasis: {amplitude: 1, frequency: 0.5},
            }),
            at(0.5, {amplitude: 0.9}),
            at(1, {amplitude: 0.1}),
          ],
          frequency: [at(0, {frequency: 0.2}), at(1, {frequency: 0.8})],
        },
      },
    },
  };
}

const silence = {
  version: {major: 1, minor: 0, patch: 0},
  signals: {continuous: {envelopes: {amplitude: [], frequency: []}}},
};

/** Writes the sounds into `folder` and returns the project's content */
function sampleProject(folder) {
  const clip = (clipId, name, data, sound, extra) => {
    let audioAsset;
    if (sound) {
      audioAsset = {path: path.join(folder, `${clipId}.wav`)};
      writeWav(audioAsset.path, sound);
    }
    return {
      clipId,
      name,
      haptic: data,
      audioAsset,
      lastUpdate: Date.now(),
      ...extra,
    };
  };
  return {
    version: {major: 1, minor: 0, patch: 0},
    state: {sessionId: 'test-desktop', clipId: 'with-sound'},
    metadata: {name: 'Test desktop'},
    clips: [
      clip('with-sound', 'With sound', haptic(1), 1),
      clip('without-sound', 'Without sound', haptic(1)),
      clip('without-haptics', 'Without haptics', silence),
      clip('trimmed', 'Trimmed at 1 s', haptic(2), 2, {trimAt: 1}),
      clip('short', '50 ms', haptic(0.05), 0.05),
      clip('long', '30 s', haptic(30), 30),
    ],
    groups: [
      {
        id: 'cases',
        name: 'Cases',
        isFolder: true,
        clips: [
          'with-sound',
          'without-sound',
          'without-haptics',
          'trimmed',
        ],
      },
      {id: 'lengths', name: 'Lengths', isFolder: true, clips: ['short', 'long']},
    ],
  };
}

module.exports = {sampleProject};
