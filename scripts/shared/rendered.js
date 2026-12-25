/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

// Simpler over rendered clips. AHAP envelope values are square roots of the
// clip's own numbers, a transient's sharpness is not.

const {effective, limit, strengthLimit, rangeLimit, FULL} = require('./units');

const INTENSITY = 'HapticIntensityControl';
const SHARPNESS = 'HapticSharpnessControl';

const toPoints = (curve) =>
  curve.ParameterCurveControlPoints.map((p) => [p.Time, p.ParameterValue]);
const fromPoints = (points) => points.map(([Time, ParameterValue]) => ({ParameterValue, Time}));

function continuousPattern(pattern, s) {
  const curve = (id) => pattern.find((p) => p.ParameterCurve?.ParameterID === id)?.ParameterCurve;
  const out = structuredClone(pattern);
  const of = (id) => out.find((p) => p.ParameterCurve?.ParameterID === id)?.ParameterCurve;
  if (s.fixedStrength) {
    const {limits, map} = strengthLimit(Math.sqrt(FULL));
    of(INTENSITY).ParameterCurveControlPoints = fromPoints(limit(toPoints(curve(INTENSITY)), limits, map));
  }
  const {limits, map} = rangeLimit(Math.sqrt(s.low), Math.sqrt(s.high));
  const tune = (v) => (s.fixedFrequency ? Math.sqrt(s.middle) : map(v));
  if (curve(SHARPNESS)) {
    const points = toPoints(curve(SHARPNESS));
    of(SHARPNESS).ParameterCurveControlPoints = fromPoints(
      s.fixedFrequency ? points.map(([t]) => [t, tune()]) : limit(points, limits, map),
    );
  } else if (tune(0) !== 0) {
    const times = toPoints(curve(INTENSITY)).map((p) => p[0]);
    const ParameterCurveControlPoints = fromPoints([times[0], times[times.length - 1]].map((t) => [t, tune(0)]));
    const at = out.findIndex((p) => p.ParameterCurve?.ParameterID === INTENSITY);
    out.splice(at + 1, 0, {
      ParameterCurve: {ParameterCurveControlPoints, ParameterID: SHARPNESS, Time: times[0]},
    });
  }
  return out;
}

function transientPattern(pattern, s) {
  return pattern.flatMap(({Event}) => {
    const value = (id) => Event.EventParameters.find((p) => p.ParameterID === id).ParameterValue;
    const strength = value('HapticIntensity');
    if (s.fixedStrength && strength * strength < FULL) return [];
    const sharpness = s.fixedFrequency
      ? s.middle
      : rangeLimit(s.low, s.high).map(value('HapticSharpness'));
    const EventParameters = [
      {ParameterID: 'HapticIntensity', ParameterValue: s.fixedStrength ? 1 : strength},
      {ParameterID: 'HapticSharpness', ParameterValue: sharpness},
    ];
    return [{Event: {...Event, EventParameters}}];
  });
}

function simplerAhap({continuous, transients}, settings) {
  const s = effective(settings);
  const events = s.emphasis && transients ? transientPattern(transients.Pattern, s) : [];
  return {
    continuous: {...continuous, Pattern: continuousPattern(continuous.Pattern, s)},
    transients: events.length ? {...transients, Pattern: events} : null,
  };
}

function simplerWaveform({amplitudes, timings}, settings) {
  const {fixedStrength} = effective(settings);
  return {
    amplitudes: fixedStrength ? amplitudes.map((v) => (v / 255 >= FULL ? 255 : 0)) : amplitudes,
    timings,
  };
}

module.exports = {simplerAhap, simplerWaveform};
