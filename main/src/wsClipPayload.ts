/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/**
 * What the desktop answers a phone, and what it accepts from one.
 * A phone that connects with `protocol=2` gets the clip's id and `null` for a clip
 * without haptics (or an id the project does not have), haptics cut at the trim with
 * `trimAt` (seconds), and the version of the clip's sound; `get_ahap`, `get_android` and
 * `get_android_pwle` leave the emphasis out if it asks with `emphasis: false`. Any other device gets the
 * replies the older apps know.
 * A clip picked on one phone is announced once to every paired phone, the one that
 * picked it included; the window does not report it back.
 */
import fs from 'fs';
import os from 'os';
import _, {omit} from 'lodash';
import {Socket} from 'socket.io';

import Logger from './common/logger';
import Project, {Clip} from './common/project';
import {verifyAudioAssetPath} from './common/project/assetSecurity';
import {
  getFileMimeType,
  sanitizedEnvelopes,
  trimmedHapticData,
} from './common/utils';
import {
  getAmplitudeAndTimingArrays,
  getPwleControlPoints,
  hapticDataToSplitAhap,
  HapticData,
} from './hapticsSdk';

const PROTOCOL = 2;

export const speaksProtocol2 = (client: Socket): boolean =>
  client.handshake.query.protocol === String(PROTOCOL);

export interface PhoneRequest {
  authCode: string;
  clipId: string;
  binary: boolean;
  emphasis?: boolean;
  gain?: number;
  sampleRate?: number;
}

/**
 * Reads the arguments of a phone's request, which can be anything at all.
 * The native renderer aborts the whole process on a sample rate it cannot work
 * with, and its timings are whole milliseconds, hence the ranges.
 */
export function readRequest(args: unknown): PhoneRequest {
  const raw = (
    typeof args === 'object' && args !== null ? args : {}
  ) as Record<string, unknown>;
  const text = (value: unknown) => (typeof value === 'string' ? value : '');
  const within = (value: unknown, min: number, max: number) =>
    typeof value === 'number' && value >= min && value <= max
      ? value
      : undefined;
  return {
    authCode: text(raw.authCode),
    clipId: text(raw.clipId),
    binary: Boolean(raw.binary),
    emphasis: typeof raw.emphasis === 'boolean' ? raw.emphasis : undefined,
    gain: within(raw.gain, 0, 100),
    sampleRate: within(raw.sampleRate, 1, 1000),
  };
}

/** Tells a phone whether the sound it holds is still the one in the file */
function soundVersion(file: string): string {
  const {size, mtimeMs} = fs.statSync(file);
  return `${size}-${mtimeMs}`;
}

const trimOf = (clip?: Clip): number | undefined =>
  typeof clip?.trimAt === 'number' && clip.trimAt > 0 ? clip.trimAt : undefined;

const trimField = (clip?: Clip): {trimAt?: number} => {
  const trimAt = trimOf(clip);
  return trimAt === undefined ? {} : {trimAt};
};

function phoneHaptic(
  clip: Clip | undefined,
  isNew: boolean,
  emphasis?: boolean,
): HapticData | undefined {
  try {
    let data = clip?.haptic && sanitizedEnvelopes(clip.haptic);
    if (!data || !isNew) return data;
    const trimAt = trimOf(clip);
    if (trimAt !== undefined) data = trimmedHapticData(data, trimAt);
    if (emphasis === false) {
      const {envelopes} = data.signals.continuous;
      envelopes.amplitude = envelopes.amplitude.map(p => omit(p, 'emphasis'));
    }
    return data;
  } catch (error) {
    Logger.logError(error as Error);
    return undefined;
  }
}

/** The reply to `get_clip` and `get_current_clip`, and the `clip_update` message */
export function clipMessage(
  clipId: string,
  clip: Clip | undefined,
  isNew: boolean,
): object {
  const data = phoneHaptic(clip, isNew);
  if (!clip || !data) return isNew ? {clipId, haptic: null} : {};
  const {
    settings,
    name,
    audioAsset,
    waveform,
    markers = [],
    lastUpdate = Date.now(),
    playhead = 0,
  } = clip;
  const file = audioAsset?.path;
  const exists = file ? fs.existsSync(file) : false;
  return {
    audio: {
      path: file,
      name,
      exists,
      ...(isNew && file && exists && {version: soundVersion(file)}),
    },
    clipId: clip.clipId,
    haptic: JSON.stringify(data),
    settings,
    svg: waveform,
    markers,
    lastUpdate,
    name,
    playhead,
    ...(isNew && trimField(clip)),
  };
}

function render<T>(
  clip: Clip | undefined,
  request: PhoneRequest,
  isNew: boolean,
  renderer: (data: HapticData) => T,
): T | undefined {
  const data = phoneHaptic(clip, isNew, request.emphasis);
  try {
    return data && renderer(data);
  } catch (error) {
    Logger.logError(error as Error);
    return undefined;
  }
}

/** What a new app needs beside the rendered clip */
const extras = (
  clip: Clip | undefined,
  {emphasis}: PhoneRequest,
  rendered: unknown,
) => ({
  ...(rendered !== undefined && trimField(clip)),
  ...(emphasis !== undefined && {emphasis}),
});

/** The reply to `get_ahap`; none for an older app and a clip without haptics */
export function ahapMessage(
  clip: Clip | undefined,
  request: PhoneRequest,
  isNew: boolean,
): object | undefined {
  const {clipId} = request;
  const ahap = render(clip, request, isNew, hapticDataToSplitAhap);
  if (isNew) return {clipId, ahap: ahap ?? null, ...extras(clip, request, ahap)};
  return ahap && {ahap, clipId};
}

/** The reply to `get_android`; none for an older app and a clip without haptics */
export function androidMessage(
  clip: Clip | undefined,
  request: PhoneRequest,
  isNew: boolean,
): object | undefined {
  const {clipId, gain, sampleRate} = request;
  const data = render(clip, request, isNew, haptic =>
    getAmplitudeAndTimingArrays(haptic, gain, sampleRate),
  );
  if (isNew) return {clipId, data: data ?? null, ...extras(clip, request, data)};
  return data && {clipId, data};
}

/** The reply to `get_android_pwle`; none for an older app and a clip without haptics */
export function pwleMessage(
  clip: Clip | undefined,
  request: PhoneRequest,
  isNew: boolean,
): object | undefined {
  const {clipId, gain} = request;
  const data = render(clip, request, isNew, haptic =>
    getPwleControlPoints(haptic, gain),
  );
  if (isNew) return {clipId, data: data ?? null, ...extras(clip, request, data)};
  return data && {clipId, data};
}

/** `current_project`, both as a reply and as the desktop's own message */
export function projectMessage(): object {
  const clips = Project.instance.getClips().map(clip => {
    const {name, clipId, lastUpdate, audioAsset} = clip;
    const mime = audioAsset ? getFileMimeType(audioAsset?.path) : '';
    return {name, clipId, lastUpdate, mime};
  });
  return {
    id: Project.instance.getState().sessionId,
    clips,
    name: Project.instance.getName(),
    groups: Project.instance.getGroups(),
    currentClipId: Project.instance.getCurrentClip()?.clipId || '',
    lastUpdate: _.max(_.compact(clips.map(c => c.lastUpdate))),
    protocol: PROTOCOL,
    // As the announcement names it, for a phone that was given the address
    hostname: os.hostname(),
  };
}

/** The reply to `get_audio`; older apps read a data URI, others ask for bytes */
export async function audioMessage(
  clipId: string,
  binary: boolean,
): Promise<object> {
  const assetPath = Project.instance.getClipById(clipId)?.audioAsset?.path;
  try {
    const audioPath = assetPath
      ? await verifyAudioAssetPath(assetPath)
      : undefined;
    if (audioPath) {
      const audio = await fs.promises.readFile(audioPath);
      if (binary) return {audio, clipId};
      const uri = `data:${getFileMimeType(audioPath)};base64,${audio.toString('base64')}`;
      return {audio: uri, clipId};
    }
  } catch (error) {
    Logger.logError(error as Error);
  }
  return {audio: null, clipId};
}
