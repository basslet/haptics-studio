/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/* eslint-disable @typescript-eslint/no-unsafe-assignment */
/* eslint-disable @typescript-eslint/no-unsafe-member-access */
import _ from 'lodash';
import path from 'path';
import fs from 'fs';

import {io, Socket} from 'socket.io-client';
import mockDataModel from './mocks/datamodel';
import mockSettings from './mocks/settings';
import mockSvg from './mocks/svg';

import Constants from '../src/common/constants';
import WSServer from '../src/wsServer';
import Project, {Clip, ProjectContent} from '../src/common/project';
import * as Utils from '../src/common/utils';
import Configs from '../src/common/configs';
import MainApplication from '../src/application';
import {
  getAmplitudeAndTimingArrays,
  hapticDataToSplitAhap,
  HapticData,
} from '../src/hapticsSdk';

type Message = [string, any];

interface Phone {
  socket: Socket;
  received: Message[];
}

const audioPath = path.join(__dirname, 'samples', 'audio.wav');
const haptic = mockDataModel as HapticData;
const makeClip = (clipId: string, extra: Partial<Clip> = {}): Clip => ({
  clipId,
  name: clipId,
  audioAsset: {path: audioPath},
  haptic,
  waveform: mockSvg,
  settings: mockSettings,
  lastUpdate: 1000,
  ...extra,
});

const projectContent: ProjectContent = {
  version: {major: 1, minor: 0, patch: 0},
  state: {sessionId: 'session', clipId: 'plain'},
  metadata: {name: 'phones'},
  clips: [
    makeClip('plain'),
    makeClip('empty', {
      audioAsset: undefined,
      haptic: Utils.createEmptyHaptic(),
    }),
    makeClip('none', {haptic: undefined}),
    makeClip('trimmed', {trimAt: 0.45}),
  ],
  groups: [],
};

const clipBytes = (clipId: string, data: HapticData = haptic) => ({
  audio: {path: audioPath, name: clipId, exists: true},
  clipId,
  haptic: JSON.stringify(Utils.sanitizedEnvelopes(data)),
  settings: mockSettings,
  svg: mockSvg,
  markers: [],
  lastUpdate: 1000,
  name: clipId,
  playhead: 0,
});

describe('Websocket Server, phones', () => {
  const phones: Phone[] = [];

  const connect = async (
    deviceId: string,
    query: Record<string, string> = {},
  ): Promise<Phone> => {
    const socket = io(
      `${Constants.WS.PROTOCOL}://localhost:${Constants.WS.PORT}`,
      {
        path: Constants.WS.PATH,
        query: {deviceId, ...query},
        forceNew: true,
      },
    );
    const phone: Phone = {socket, received: []};
    socket.onAny((event: string, payload: unknown) => {
      if (!event.startsWith('auth_')) phone.received.push([event, payload]);
    });
    phones.push(phone);
    await new Promise<void>(resolve => socket.on('connect', () => resolve()));
    return phone;
  };

  const next = (phone: Phone, event: string): Promise<any> =>
    new Promise(resolve => phone.socket.once(event, resolve));

  const ask = (phone: Phone, event: string, args?: unknown): Promise<any> => {
    const reply = next(phone, event);
    phone.socket.emit(event, args);
    return reply;
  };

  // Everything the server sent to `phone` before this has arrived once its own reply has
  const settled = async (phone: Phone): Promise<Message[]> => {
    await ask(phone, 'metadata');
    return phone.received.filter(([event]) => event !== 'metadata');
  };

  beforeAll(() => {
    WSServer.instance.start();
  });

  afterAll(async () => {
    await WSServer.instance.stop();
  });

  beforeEach(() => {
    jest.spyOn(Configs.instance, 'isDeviceKnown').mockReturnValue(true);
    jest.spyOn(MainApplication.instance, 'sendToUI').mockReturnValue();
    jest.spyOn(Utils, 'getAppVersion').mockReturnValue('1.2.3');
    Project.instance.loadContent(_.cloneDeep(projectContent));
  });

  afterEach(async () => {
    for (const {socket} of phones.splice(0)) socket.disconnect();
    // Let the server see the disconnects before the next test connects
    await new Promise(resolve => setTimeout(resolve, 20));
  });

  describe('for a device that did not ask for protocol 2', () => {
    let old: Phone;
    beforeEach(async () => {
      old = await connect('old');
    });

    const same = (actual: unknown, expected: unknown) =>
      expect(JSON.stringify(actual)).toBe(JSON.stringify(expected));

    it.each(['plain', 'trimmed'])('gets the whole clip %s', async clipId => {
      same(await ask(old, 'get_clip', {clipId}), clipBytes(clipId));
    });

    it.each(['empty', 'none', 'unknown'])(
      'gets an empty object for the clip %s',
      async clipId => {
        same(await ask(old, 'get_clip', {clipId}), {});
      },
    );

    it('gets the current clip and its updates', async () => {
      same(await ask(old, 'get_current_clip'), clipBytes('plain'));
      const update = next(old, 'clip_update');
      WSServer.instance.sendClipUpdate('none');
      same(await update, {});
    });

    it('gets ahap and waveform with emphasis, whatever it asks', async () => {
      const args = {clipId: 'trimmed', emphasis: false};
      const data = Utils.sanitizedEnvelopes(haptic)!;
      same(await ask(old, 'get_ahap', args), {
        ahap: hapticDataToSplitAhap(data),
        clipId: 'trimmed',
      });
      same(await ask(old, 'get_android', args), {
        clipId: 'trimmed',
        data: getAmplitudeAndTimingArrays(data),
      });
    });

    it('gets no ahap and no waveform for a clip without haptics', async () => {
      for (const clipId of ['empty', 'none', 'unknown']) {
        old.socket.emit('get_ahap', {clipId});
        old.socket.emit('get_android', {clipId});
      }
      expect(await settled(old)).toEqual([]);
    });

    it('gets the metadata and the audio', async () => {
      same(await ask(old, 'metadata'), {version: '1.2.3'});
      same(await ask(old, 'get_audio', {clipId: 'plain'}), {
        audio: `data:audio/wav;base64,${fs.readFileSync(audioPath).toString('base64')}`,
        clipId: 'plain',
      });
    });
  });
});
