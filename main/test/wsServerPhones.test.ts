/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/* eslint-disable @typescript-eslint/no-unsafe-assignment */
/* eslint-disable @typescript-eslint/no-unsafe-member-access */
import _ from 'lodash';
import os from 'os';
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
  getPwleControlPoints,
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

/** The sound's size and time, as a `protocol=2` device is told them */
const soundVersion = (file: string) => {
  const {size, mtimeMs} = fs.statSync(file);
  return `${size}-${mtimeMs}`;
};

const newClipBytes = (clipId: string, data: HapticData) => ({
  ...clipBytes(clipId, data),
  audio: {
    path: audioPath,
    name: clipId,
    exists: true,
    version: soundVersion(audioPath),
  },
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

    it('gets the envelope of the whole clip, whatever it asks', async () => {
      const args = {clipId: 'trimmed', emphasis: false};
      const data = Utils.sanitizedEnvelopes(haptic)!;
      same(await ask(old, 'get_android_pwle', args), {
        clipId: 'trimmed',
        data: getPwleControlPoints(data),
      });
    });

    it('gets no ahap, waveform or envelope for a clip without haptics', async () => {
      for (const clipId of ['empty', 'none', 'unknown']) {
        old.socket.emit('get_ahap', {clipId});
        old.socket.emit('get_android', {clipId});
        old.socket.emit('get_android_pwle', {clipId});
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

  describe('for every device', () => {
    let asker: Phone;
    let other: Phone;
    beforeEach(async () => {
      asker = await connect('asker', {protocol: '2'});
      other = await connect('other');
    });

    it.each([
      ['metadata', undefined, 'metadata'],
      ['get_clip', {clipId: 'plain'}, 'get_clip'],
      ['get_current_clip', undefined, 'get_current_clip'],
      ['current_project', undefined, 'current_project'],
      ['get_audio', {clipId: 'plain'}, 'get_audio'],
      ['get_audio', {clipId: 'plain', binary: true}, 'get_audio_binary'],
      ['get_audio', {clipId: 'none-such'}, 'get_audio'],
      ['get_ahap', {clipId: 'plain'}, 'get_ahap'],
      ['get_android', {clipId: 'plain'}, 'get_android'],
      ['get_android_pwle', {clipId: 'plain'}, 'get_android_pwle'],
    ])('answers %s %j to the asker only', async (event, args, reply) => {
      const answer = next(asker, reply);
      asker.socket.emit(event, args);
      await answer;
      // `metadata` is what `settled` asks itself, so it is not filtered out here
      await settled(other);
      expect(other.received.filter(([name]) => name === reply)).toHaveLength(
        reply === 'metadata' ? 1 : 0,
      );
    });

    it('says which protocol the desktop speaks', async () => {
      expect(await ask(other, 'current_project')).toMatchObject({protocol: 2});
      const pushed = next(asker, 'current_project');
      WSServer.instance.sendCurrentProject();
      expect(await pushed).toMatchObject({protocol: 2, currentClipId: 'plain'});
    });

    it('names the computer as the announcement does', async () => {
      const hostname = os.hostname();
      expect(await ask(other, 'current_project')).toMatchObject({hostname});
      const pushed = next(asker, 'current_project');
      WSServer.instance.sendCurrentProject();
      expect(await pushed).toMatchObject({hostname, name: 'phones'});
    });

    it('sends what the desktop sends by itself to all', async () => {
      for (const [event, send] of [
        ['current_project', () => WSServer.instance.sendCurrentProject()],
        ['current_clip', () => WSServer.instance.sendCurrentClip()],
        ['clip_update', () => WSServer.instance.sendClipUpdate('plain')],
        ['project_close', () => WSServer.instance.sendProjectClose()],
      ] as const) {
        const both = [next(asker, event), next(other, event)];
        send();
        await Promise.all(both);
      }
    });

    it('tells every phone each of several quick picks once, in order', async () => {
      const picks = ['trimmed', 'empty', 'plain'];
      for (const clipId of picks) {
        other.socket.emit('set_current_clip', {clipId});
      }
      await settled(other);
      for (const phone of [asker, other]) {
        expect(await settled(phone)).toEqual(
          picks.map(currentClipId => ['current_clip', {currentClipId}]),
        );
      }
    });

    it('tells the phones what the desktop chooses after a pick, the same clip too', async () => {
      const told = next(other, 'current_clip');
      asker.socket.emit('set_current_clip', {clipId: 'trimmed'});
      await told;
      WSServer.instance.sendCurrentClip();
      expect(await settled(other)).toHaveLength(2);
    });

    it('does not announce a clip that does not exist', async () => {
      asker.socket.emit('set_current_clip', {clipId: 'unknown'});
      await settled(asker);
      expect(await settled(other)).toEqual([]);
    });
  });

  describe('for a device that asked for protocol 2', () => {
    let phone: Phone;
    beforeEach(async () => {
      phone = await connect('new', {protocol: '2'});
    });

    const cut = Utils.trimmedHapticData(
      Utils.sanitizedEnvelopes(haptic)!,
      0.45,
    );
    const flat = (data: HapticData): HapticData => {
      const result = _.cloneDeep(data);
      const {envelopes} = result.signals.continuous;
      envelopes.amplitude = envelopes.amplitude.map(p => _.omit(p, 'emphasis'));
      return result;
    };

    it.each(['empty', 'none', 'unknown'])(
      'gets the id and null for the clip %s',
      async clipId => {
        expect(await ask(phone, 'get_clip', {clipId})).toEqual({
          clipId,
          haptic: null,
        });
        expect(await ask(phone, 'get_ahap', {clipId})).toEqual({
          clipId,
          ahap: null,
        });
        expect(
          await ask(phone, 'get_android', {clipId, emphasis: false}),
        ).toEqual({clipId, data: null, emphasis: false});
        expect(await ask(phone, 'get_android_pwle', {clipId})).toEqual({
          clipId,
          data: null,
        });
        const update = next(phone, 'clip_update');
        WSServer.instance.sendClipUpdate(clipId);
        expect(await update).toEqual({clipId, haptic: null});
      },
    );

    it('gets the id and null as the current clip, too', async () => {
      Project.instance.updateState('none', 'session');
      expect(await ask(phone, 'get_current_clip')).toEqual({
        clipId: 'none',
        haptic: null,
      });
      Project.instance.updateState('', 'session');
      expect(await ask(phone, 'get_current_clip')).toEqual({
        clipId: '',
        haptic: null,
      });
    });

    it('gets the haptics up to the trim, and where it is', async () => {
      const expected = {...newClipBytes('trimmed', cut), trimAt: 0.45};
      expect(await ask(phone, 'get_clip', {clipId: 'trimmed'})).toEqual(
        expected,
      );
      Project.instance.updateState('trimmed', 'session');
      expect(await ask(phone, 'get_current_clip')).toEqual(expected);
      const update = next(phone, 'clip_update');
      WSServer.instance.sendClipUpdate();
      expect(await update).toEqual(expected);
      expect(await ask(phone, 'get_ahap', {clipId: 'trimmed'})).toEqual({
        clipId: 'trimmed',
        ahap: hapticDataToSplitAhap(cut),
        trimAt: 0.45,
      });
      expect(await ask(phone, 'get_android', {clipId: 'trimmed'})).toEqual({
        clipId: 'trimmed',
        data: getAmplitudeAndTimingArrays(cut),
        trimAt: 0.45,
      });
      expect(await ask(phone, 'get_android_pwle', {clipId: 'trimmed'})).toEqual(
        {clipId: 'trimmed', data: getPwleControlPoints(cut), trimAt: 0.45},
      );
    });

    it('gets the envelope with the gain it asks for', async () => {
      const data = Utils.sanitizedEnvelopes(haptic)!;
      const args = {clipId: 'plain', gain: 0.5};
      const reply = await ask(phone, 'get_android_pwle', args);
      expect(reply).toEqual({
        clipId: 'plain',
        data: getPwleControlPoints(data, 0.5),
      });
      expect(reply.data).not.toEqual(getPwleControlPoints(data));
    });

    it('is told a version of the sound that changes with the file', async () => {
      const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'sound-'));
      const file = path.join(folder, 'audio.wav');
      fs.copyFileSync(audioPath, file);
      Project.instance.getClipById('plain')!.audioAsset = {path: file};
      const version = async () =>
        (await ask(phone, 'get_clip', {clipId: 'plain'})).audio.version;

      const first = await version();
      expect(first).toBe(soundVersion(file));
      // Exported again over the same file, with the same length
      fs.utimesSync(file, new Date(), new Date(Date.now() + 5000));
      expect(await version()).not.toBe(first);
      fs.appendFileSync(file, 'more');
      expect(await version()).toBe(soundVersion(file));

      fs.rmSync(folder, {recursive: true});
      const gone = await ask(phone, 'get_clip', {clipId: 'plain'});
      expect(gone.audio).toEqual({path: file, name: 'plain', exists: false});
    });

    it('gets no trim for a trimmed clip without haptics', async () => {
      Project.instance.getClipById('none')!.trimAt = 0.45;
      const clipId = 'none';
      expect(await ask(phone, 'get_clip', {clipId})).toEqual({
        clipId,
        haptic: null,
      });
      expect(await ask(phone, 'get_ahap', {clipId})).toEqual({
        clipId,
        ahap: null,
      });
      expect(await ask(phone, 'get_android', {clipId, emphasis: true})).toEqual({
        clipId,
        data: null,
        emphasis: true,
      });
    });

    it('gets ahap and waveform without emphasis when it asks', async () => {
      const data = Utils.sanitizedEnvelopes(haptic)!;
      const args = {clipId: 'plain', emphasis: false};
      expect(await ask(phone, 'get_ahap', args)).toEqual({
        clipId: 'plain',
        ahap: hapticDataToSplitAhap(flat(data)),
        emphasis: false,
      });
      const waveform = await ask(phone, 'get_android', args);
      expect(waveform).toEqual({
        clipId: 'plain',
        data: getAmplitudeAndTimingArrays(flat(data)),
        emphasis: false,
      });
      expect(waveform.data).not.toEqual(getAmplitudeAndTimingArrays(data));
      expect(await ask(phone, 'get_android_pwle', args)).toEqual({
        clipId: 'plain',
        data: getPwleControlPoints(flat(data)),
        emphasis: false,
      });
      // The project keeps its emphasis
      expect(Project.instance.getClipById('plain')?.haptic).toEqual(haptic);
    });

    it('gets a trim update that other devices do not', async () => {
      const old = await connect('old');
      const update = next(phone, 'clip_update');
      WSServer.instance.sendClipUpdate('trimmed', true);
      expect(await update).toMatchObject({clipId: 'trimmed', trimAt: 0.45});
      expect(await settled(old)).toEqual([]);
    });

    it.each([
      undefined,
      null,
      42,
      'plain',
      [],
      {clipId: 42},
      {clipId: {}},
      {clipId: 'x'.repeat(1e6)},
      {clipId: 'plain', gain: 'loud', sampleRate: 'fast'},
      {clipId: 'plain', gain: -1, sampleRate: 1e12},
      {clipId: 'plain', gain: 1e308, sampleRate: -5},
      {clipId: 'plain', gain: null, sampleRate: 1e-12},
      {clipId: 'plain', emphasis: 'no', binary: 'yes'},
      {clipId: 'plain', gain: 100, sampleRate: 1},
      {clipId: 'plain', gain: 0, sampleRate: 1000},
    ])('survives the arguments %#', async args => {
      // `trimmed` is in none of the arguments, so this reply is the last one asked for
      const alive = new Promise(resolve => {
        phone.socket.on('get_android', (res: {clipId: string}) => {
          if (res.clipId === 'trimmed') resolve(res);
        });
      });
      for (const event of [
        'auth_request',
        'metadata',
        'get_clip',
        'get_current_clip',
        'set_current_clip',
        'current_project',
        'get_audio',
        'get_ahap',
        'get_android',
        'get_android_pwle',
      ]) {
        phone.socket.emit(event, args);
      }
      phone.socket.emit('get_android', {clipId: 'trimmed'});
      expect(await alive).toHaveProperty('data.amplitudes');
    });

    it('survives a clip whose haptics are broken', async () => {
      Project.instance.getClipById('plain')!.haptic = {} as HapticData;
      expect(await ask(phone, 'get_clip', {clipId: 'plain'})).toEqual({
        clipId: 'plain',
        haptic: null,
      });
    });

    it('survives an error event', async () => {
      // Reserved on the client, so the packet is written by hand
      phone.socket.io.engine.send('2["error"]');
      await ask(phone, 'metadata');
    });
  });

  describe('for a device that is not paired', () => {
    const stranger = () => {
      jest.spyOn(Configs.instance, 'isDeviceKnown').mockReturnValue(false);
      return connect('stranger');
    };
    const pause = () => new Promise(resolve => setTimeout(resolve, 20));

    it('survives an error event with a message that cannot be printed', async () => {
      const phone = await stranger();
      phone.socket.io.engine.send(
        '2["error",{"message":{"toString":1,"valueOf":1}}]',
      );
      expect(await ask(phone, 'auth_request', {})).toEqual({status: 'error'});
    });

    it.each([
      ['older', 0],
      ['newer', 1],
    ])(
      'survives the %s of two connections of one device closing',
      async (_name, closed) => {
        const both = [await stranger(), await stranger()];
        both[closed].socket.disconnect();
        await pause();
        const left = both[1 - closed];
        expect(await ask(left, 'auth_request', {authCode: 'no'})).toEqual({
          status: 'error',
        });
        const addKnown = jest
          .spyOn(Configs.instance, 'addDeviceToKnownList')
          .mockReturnValue();
        const {authCode} = WSServer.instance as unknown as {authCode: string};
        expect(await ask(left, 'auth_request', {authCode})).toEqual({
          status: 'ok',
        });
        expect(addKnown).toHaveBeenCalledWith('stranger');
        expect(Object.keys(WSServer.instance.getDevicesInfo())).toEqual([
          'stranger',
        ]);
        expect(await ask(left, 'metadata')).toEqual({version: '1.2.3'});
      },
    );

    it('gives the second of two waiting devices a new code the window shows', async () => {
      const known = new Set<string>();
      jest
        .spyOn(Configs.instance, 'isDeviceKnown')
        .mockImplementation(id => known.has(id));
      jest
        .spyOn(Configs.instance, 'addDeviceToKnownList')
        .mockImplementation(id => void known.add(id));
      let codes = 0;
      jest
        .spyOn(Utils, 'generateRandomDigits')
        .mockImplementation(() => `${1000 + codes++}`);
      const shown = (): string =>
        jest
          .mocked(MainApplication.instance.sendToUI)
          .mock.calls.filter(([channel]) => channel === 'ws_auth_code')
          .map(([, payload]) => (payload as {authCode: string}).authCode)
          .pop()!;
      // A code from an earlier test may still be in force
      WSServer.instance.runAuthorizationWorkflow();

      const one = await connect('one');
      const two = await connect('two');
      await ask(two, 'auth_request', {});
      const first = shown();

      expect(await ask(one, 'auth_request', {authCode: first})).toEqual({
        status: 'ok',
      });
      expect(shown()).not.toBe(first);
      expect(await ask(two, 'auth_request', {authCode: first})).toEqual({
        status: 'error',
      });
      expect(await ask(two, 'auth_request', {authCode: shown()})).toEqual({
        status: 'ok',
      });
    });

    it.each([undefined, null, 'x', {authCode: 42}])(
      'survives auth_request %j',
      async args => {
        jest.spyOn(Configs.instance, 'isDeviceKnown').mockReturnValue(false);
        const phone = await connect('stranger');
        expect(await ask(phone, 'auth_request', args)).toEqual({
          status: 'error',
        });
      },
    );
  });
});
