/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import fs from 'fs';
import {toBeDeepCloseTo} from 'jest-matcher-deep-close-to';
import os from 'os';
import path from 'path';

const {build} = require('../../scripts/build_shared');
const {shape, ring, simplerShape} = require('../../scripts/shared/units');
const {simplerAhap, simplerWaveform} = require('../../scripts/shared/rendered');

expect.extend({toBeDeepCloseTo});

const shared = path.join(__dirname, '..', '..', 'companion', 'shared');

function tree(root: string): Record<string, Buffer> {
  const files: Record<string, Buffer> = {};
  for (const folder of ['clips', 'expected']) {
    const dir = path.join(root, folder);
    for (const name of fs.existsSync(dir) ? fs.readdirSync(dir).sort() : []) {
      files[`${folder}/${name}`] = fs.readFileSync(path.join(dir, name));
    }
  }
  return files;
}

const readJson = (file: string) =>
  JSON.parse(fs.readFileSync(path.join(shared, file), 'utf8'));

describe('companion/shared', () => {
  let out: string;
  beforeAll(() => {
    out = fs.mkdtempSync(path.join(os.tmpdir(), 'shared-'));
  });
  afterAll(() => fs.rmSync(out, {recursive: true, force: true}));

  it('is what the script writes, byte for byte, twice in a row', () => {
    build(out, require('HapticsSdkNapi'));
    const first = tree(out);
    build(out, require('HapticsSdkNapi'));
    const committed = tree(shared);
    expect(Object.keys(first).length).toBeGreaterThan(0);
    expect(Object.keys(committed)).toEqual(Object.keys(first));
    const second = tree(out);
    expect(Object.keys(second)).toEqual(Object.keys(first));
    for (const [name, bytes] of Object.entries(second)) {
      expect([name, bytes.equals(first[name])]).toEqual([name, true]);
      expect([name, bytes.equals(committed[name])]).toEqual([name, true]);
    }
  });

  it('has the demos of the design, each with its sound and files', () => {
    const {clips} = readJson('clips/index.json');
    const demos = clips.filter((c: any) => c.use === 'demo');
    expect(demos.map((c: any) => c.name)).toEqual([
      'Kick',
      'Switch',
      'Snow step',
      'Sword hit',
      'Gear',
      'Mallet',
      'Rowing',
      'Rain',
    ]);
    expect(fs.existsSync(path.join(shared, 'clips', 'LICENSE.txt'))).toBe(true);
    for (const clip of clips) {
      expect(fs.existsSync(path.join(shared, 'clips', clip.file))).toBe(true);
      if (clip.use === 'demo') expect(clip.sound).toBeTruthy();
      if (clip.sound) {
        expect(fs.existsSync(path.join(shared, 'clips', clip.sound))).toBe(true);
      }
    }
  });

  it('names no phone platform in what ships inside the apps', () => {
    const dir = path.join(shared, 'clips');
    for (const name of fs.readdirSync(dir)) {
      const text = name.endsWith('.json')
        ? fs.readFileSync(path.join(dir, name), 'utf8')
        : '';
      expect(`${name} ${text}`).not.toMatch(
        /android|\bios\b|iphone|ipad|apple|google|quest/i,
      );
    }
  });

  // Worked out by hand from the kick clip: it is 785 ms, its first emphasis
  // sits at 11.020834 ms, and a turn under one second is one second.
  it('draws the kick as worked out by hand', () => {
    const kick = readJson('clips/kick.json');
    const kickShape = shape(kick.haptic);
    expect(kickShape.lengthMs).toBe(785);
    const {bars, dots} = ring(kickShape, 'oneshot', null);
    // round(72 * 785 / 1000) = 57
    expect(bars.filter((bar: unknown) => bar !== null)).toHaveLength(57);
    // bar 0 ends at 13.772 ms: between 0.402190 at 11.021 and 0.552717 at 41
    expect(bars[0][0]).toBeCloseTo(0.416, 3);
    // its centre at 6.886 ms: frequency 0.5896 -> 0.7767 gives 0.710, hue 4
    expect(bars[0][1]).toBe(4);
    expect(dots).toEqual([[0, 0.80438]]);
    // bar 3 covers 41.3 to 55.1 ms and holds the point of 0.849767 at 44 ms
    expect(bars[3][0]).toBeCloseTo(0.849767, 6);
  });

  it('has the sweep as steps, a silence and a glide', () => {
    const sweep = readJson('clips/sweep.json');
    const {lengthMs, amplitude, frequency} = shape(sweep.haptic);
    expect(lengthMs).toBe(5000);
    // low, high, low, high, low of 0.4 s, each change in 10 ms; up and down
    const course = [
      [0, 0],
      [400, 0],
      [410, 1],
      [800, 1],
      [810, 0],
      [1200, 0],
      [1210, 1],
      [1600, 1],
      [1610, 0],
      [2000, 0],
      [2200, 0],
      [3600, 1],
      [5000, 0],
    ];
    expect(frequency).toEqual(course);
    // full strength, but for the 0.2 s of silence before the glide
    expect(amplitude.filter((p: number[]) => p[1] !== 1)).toEqual([
      [2000, 0],
      [2200, 0],
    ]);
    // an envelope has a point only where the amplitude has one
    let ms = 0;
    const envelope = sweep.envelope.control_points.map((p: any) => {
      ms += p.duration_ms;
      return [ms, p.frequency];
    });
    expect(envelope).toEqual(expect.arrayContaining(course));
  });

  it('agrees with the reference on every case of Shape, Ring and Simpler', () => {
    const simpler = {
      shape: simplerShape,
      ahap: simplerAhap,
      waveform: simplerWaveform,
    };
    const close = (name: string, actual: unknown, expected: unknown) =>
      (expect({name, value: actual}) as any).toBeDeepCloseTo(
        {name, value: expected},
        3,
      );
    for (const c of readJson('expected/Shape.json')) {
      close(c.case, shape(c.haptic, c.trimAt), c.shape);
    }
    for (const c of readJson('expected/Ring.json')) {
      const {bars, dots, strokes} = c;
      close(c.case, ring(c.shape, c.mode, c.elapsedMs), {bars, dots, strokes});
    }
    for (const c of readJson('expected/Simpler.json')) {
      const reference = simpler[c.kind as keyof typeof simpler];
      if (reference) {
        close(c.case, reference(c.input, c.settings), c.output);
      } else {
        // the kinds without a reference, so that a misspelt one is not skipped
        expect(['preset', 'range']).toContain(c.kind);
      }
    }
  });
});
