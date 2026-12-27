/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

// A small reference for the arithmetic of companion/shared/README.md, used to
// write the expected results over real clips. The apps do not ship it.

const BARS = 72;
const FULL = 0.02; // "full or nothing" switches here
const SILENT_BELOW = 1 / 255; // a height below this draws the small grey dot

const toMs = (seconds) => seconds * 1000;

// The value of [time, value] points at a time; at a step, the later value.
function valueAt(points, t) {
  if (points.length === 0) return 0;
  let i = points.length - 1;
  while (i >= 0 && points[i][0] > t) i -= 1;
  if (i < 0) return points[0][1];
  const [t0, v0] = points[i];
  if (i === points.length - 1) return v0;
  const [t1, v1] = points[i + 1];
  return v0 + ((v1 - v0) * (t - t0)) / (t1 - t0);
}

// Breakpoints up to the trim, with a point interpolated at the trim itself.
function cut(points, key, trimAt) {
  const kept = points.filter((p) => p.time <= trimAt);
  const last = kept[kept.length - 1];
  const next = points[kept.length];
  if (next && !(last?.time >= trimAt)) {
    const value = valueAt(points.map((p) => [p.time, p[key]]), trimAt);
    kept.push({time: trimAt, [key]: value});
  }
  return kept;
}

const nothing = () => ({lengthMs: 0, amplitude: [], frequency: [], emphasis: []});

// From 0 on, never back, at most an hour.
const possible = (points) =>
  points.every((p, i) => p.time >= (i ? points[i - 1].time : 0) && p.time <= 3600);

const unit = (value) => Math.min(1, Math.max(0, value));

const limited = ({emphasis, ...p}) => ({
  ...p,
  amplitude: unit(p.amplitude),
  ...(emphasis && {emphasis: {amplitude: unit(emphasis.amplitude), frequency: unit(emphasis.frequency)}}),
});

function shape(haptic, trimAt) {
  const envelopes = haptic.signals.continuous.envelopes;
  let amplitude = envelopes.amplitude || [];
  let frequency = envelopes.frequency || [];
  if (!possible(amplitude) || !possible(frequency)) return nothing();
  amplitude = amplitude.map(limited);
  frequency = frequency.map((p) => ({...p, frequency: unit(p.frequency)}));
  if (trimAt > 0) {
    amplitude = cut(amplitude, 'amplitude', trimAt);
    frequency = cut(frequency, 'frequency', trimAt);
  }
  const last = amplitude[amplitude.length - 1];
  const lengthMs = last ? Math.round(toMs(last.time)) : 0;
  if (lengthMs === 0) {
    return nothing();
  }
  return {
    lengthMs,
    amplitude: amplitude.map((p) => [toMs(p.time), p.amplitude]),
    frequency: frequency.map((p) => [toMs(p.time), p.frequency]),
    emphasis: amplitude
      .filter((p) => p.emphasis)
      .map((p) => [toMs(p.time), p.emphasis.amplitude, p.emphasis.frequency]),
  };
}

function litAt(start, turn, mode, elapsedMs) {
  if (elapsedMs === null || elapsedMs < start) return false;
  if (mode !== 'loop') return elapsedMs < turn.length || elapsedMs - start < 300;
  if (elapsedMs % turn.length >= start) return true;
  // passed last in the turn before
  return elapsedMs >= turn.length && (elapsedMs % turn.length) + turn.length - start < 300;
}

function ring({lengthMs, amplitude, frequency, emphasis}, mode, elapsedMs) {
  const turnMs = mode === 'loop' ? lengthMs : Math.max(lengthMs, 1000);
  const count = lengthMs ? Math.max(1, Math.round((BARS * lengthMs) / turnMs)) : 0;
  const turn = {length: lengthMs};
  const bars = Array.from({length: BARS}, (_, i) => {
    if (i >= count) return null;
    const from = (i * lengthMs) / count;
    const to = ((i + 1) * lengthMs) / count;
    const inside = amplitude.filter(([t]) => t >= from && t <= to).map((p) => p[1]);
    const height = Math.max(valueAt(amplitude, from), valueAt(amplitude, to), ...inside);
    const hue = Math.min(5, Math.floor(valueAt(frequency, (from + to) / 2) * 6));
    return [height, hue, litAt(from, turn, mode, elapsedMs)];
  });
  return {bars, dots: dotsOf(emphasis, lengthMs, count), strokes: strokesOf(bars)};
}

// What one stroke stands for, where it draws each bar and where it draws two.
function strokesOf(bars) {
  const stroke = (group) => {
    const sounding = group.filter((bar) => bar && bar[0] >= SILENT_BELOW);
    return sounding.length ? [Math.max(...sounding.map((bar) => bar[0])), sounding[0][1]] : null;
  };
  const by = (size) =>
    Array.from({length: bars.length / size}, (_, i) => stroke(bars.slice(i * size, (i + 1) * size)));
  return {1: by(1), 2: by(2)};
}

// At most one dot in three bars, the strongest; the earlier one on a tie.
function dotsOf(emphasis, lengthMs, count) {
  const best = new Map();
  for (const [t, strength] of count ? emphasis : []) {
    const bar = Math.min(count - 1, Math.floor((t / lengthMs) * count));
    const group = Math.floor(bar / 3);
    if (!best.has(group) || strength > best.get(group)[1]) best.set(group, [bar, strength]);
  }
  return [...best.values()];
}

// What a phone really does, after the vibration method has locked some settings.
function effective({method, fixedStrength, fixedFrequency, emphasis, range}) {
  const [low, high] = range;
  return {
    fixedStrength: fixedStrength || method === 'onoff',
    fixedFrequency: fixedFrequency || method === 'waveform' || method === 'onoff',
    emphasis: emphasis && method !== 'envelope',
    low: low / 100,
    high: high / 100,
    middle: (low + high) / 200,
  };
}

const same = (a, b) => Math.abs(a[0] - b[0]) < 1e-9 && Math.abs(a[1] - b[1]) < 1e-9;

// Maps each value, adding a point where the line between two points crosses a limit.
function limit(points, limits, map) {
  const out = [];
  const push = (p) => {
    if (!out.length || !same(out[out.length - 1], p)) out.push(p);
  };
  points.forEach(([t, v], i) => {
    push([t, map(v)]);
    if (i === points.length - 1) return;
    const [t1, v1] = points[i + 1];
    limits
      .filter((l) => (v - l.at) * (v1 - l.at) < 0 || l.step(v) !== l.step(v1))
      .map((l) => ({...l, time: t + ((l.at - v) / (v1 - v)) * (t1 - t)}))
      .sort((a, b) => a.time - b.time)
      .forEach((l) => {
        push([l.time, l.step(v)]);
        push([l.time, l.step(v1)]);
      });
  });
  return out;
}

// "full or nothing": `at` is the threshold in the scale of the values.
const strengthLimit = (at) => {
  const step = (v) => (v >= at ? 1 : 0);
  return {limits: [{at, step}], map: step};
};

const rangeLimit = (low, high) => {
  const clamp = (v) => Math.min(high, Math.max(low, v));
  return {limits: [low, high].map((at) => ({at, step: () => at})), map: clamp};
};

function simplerShape(input, settings) {
  const s = effective(settings);
  const {lengthMs} = input;
  let {amplitude, frequency, emphasis} = input;
  if (s.fixedStrength) {
    const {limits, map} = strengthLimit(FULL);
    amplitude = limit(amplitude, limits, map);
  }
  const {limits, map} = rangeLimit(s.low, s.high);
  const tune = (v) => (s.fixedFrequency ? s.middle : map(v));
  if (frequency.length === 0 && lengthMs && tune(0) !== 0) {
    frequency = [[0, tune(0)], [lengthMs, tune(0)]];
  } else {
    frequency = s.fixedFrequency
      ? frequency.map(([t]) => [t, s.middle])
      : limit(frequency, limits, map);
  }
  emphasis = (s.emphasis ? emphasis : [])
    .filter((e) => !s.fixedStrength || e[1] >= FULL)
    .map(([t, a, f]) => [t, s.fixedStrength ? 1 : a, tune(f)]);
  return {lengthMs, amplitude, frequency, emphasis};
}

module.exports = {shape, ring, strokesOf, valueAt, effective, limit, strengthLimit, rangeLimit, simplerShape, FULL};
