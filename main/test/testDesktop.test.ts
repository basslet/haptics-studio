/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/* eslint-disable @typescript-eslint/no-unsafe-assignment */
/* eslint-disable @typescript-eslint/no-unsafe-member-access */
import {ChildProcess, spawn} from 'child_process';
import {createServer, Server} from 'net';
import fs from 'fs';
import os from 'os';
import path from 'path';
import {io, Socket} from 'socket.io-client';

const script = path.join(__dirname, '..', '..', 'scripts', 'test_desktop.js');
const CODE = '4321';
const PREFIX = 'haptics-test-desktop-';

jest.setTimeout(60000);

const listen = (port = 0): Promise<Server> =>
  new Promise((resolve, reject) => {
    const server = createServer();
    server.on('error', reject);
    server.listen(port, () => resolve(server));
  });

// Below the ports a system gives to outgoing connections: one of those can be
// taken again before the server that is started next listens on it.
let nextPort = 20000 + Math.floor(Math.random() * 10000);

const freePort = async (): Promise<number> => {
  const port = nextPort++;
  try {
    const server = await listen(port);
    await new Promise(resolve => server.close(resolve));
    return port;
  } catch (error) {
    if ((error as NodeJS.ErrnoException).code !== 'EADDRINUSE') throw error;
    return freePort();
  }
};

const tmpFolders = () =>
  fs.readdirSync(os.tmpdir()).filter(name => name.startsWith(PREFIX));

interface Desktop {
  process: ChildProcess;
  port: number;
  command: (name: string, body?: object) => Promise<any>;
}

const run = (args: string[]) => {
  const child = spawn(process.execPath, [script, ...args]);
  let output = '';
  const exited = new Promise<number | null>(resolve => child.on('exit', resolve));
  const ready = new Promise<boolean>(resolve => {
    const read = (chunk: Buffer) => {
      output += chunk.toString();
      if (/^ready: /m.test(output)) resolve(true);
    };
    child.stdout.on('data', read);
    child.stderr.on('data', read);
    void exited.then(() => resolve(false));
  });
  return {child, exited, ready, output: () => output};
};

const start = async (extra: string[] = []): Promise<Desktop> => {
  const port = await freePort();
  const controlPort = await freePort();
  const desktop = run([
    ...['--port', `${port}`, '--control-port', `${controlPort}`],
    ...['--code', CODE, ...extra],
  ]);
  if (!(await desktop.ready)) throw new Error(desktop.output());
  const command = async (name: string, body?: object) => {
    const response = await fetch(`http://127.0.0.1:${controlPort}/${name}`, {
      method: name === 'state' ? 'GET' : 'POST',
      body: body && JSON.stringify(body),
    });
    return {status: response.status, ...((await response.json()) as object)};
  };
  return {process: desktop.child, port, command};
};

const next = (socket: Socket, event: string): Promise<any> =>
  new Promise(resolve => socket.once(event, resolve));

const ask = (socket: Socket, event: string, args?: object): Promise<any> => {
  const reply = next(socket, event);
  socket.emit(event, args);
  return reply;
};

const sockets: Socket[] = [];
const phone = (port: number, deviceId: string): Socket => {
  const socket = io(`ws://127.0.0.1:${port}`, {
    path: '/ws',
    query: {deviceId, protocol: '2'},
    forceNew: true,
    reconnection: false,
  });
  sockets.push(socket);
  return socket;
};

const paired = async (port: number, deviceId: string): Promise<Socket> => {
  const socket = phone(port, deviceId);
  await next(socket, 'auth_required');
  expect(await ask(socket, 'auth_request', {authCode: CODE})).toEqual({
    status: 'ok',
  });
  return socket;
};

const stop = async (desktop: Desktop) => {
  const exited = new Promise(resolve => desktop.process.on('exit', resolve));
  desktop.process.kill('SIGTERM');
  await exited;
};

describe('test desktop', () => {
  let desktop: Desktop;

  afterEach(async () => {
    sockets.splice(0).forEach(socket => socket.disconnect());
    if (desktop?.process.exitCode === null) await stop(desktop);
  });

  it('pairs a phone and obeys each command', async () => {
    const before = tmpFolders();
    desktop = await start();
    const first = await paired(desktop.port, 'first');
    const second = await paired(desktop.port, 'second');

    const project = await ask(first, 'current_project');
    expect(project.protocol).toBe(2);
    expect(project.groups).toHaveLength(2);
    const ids = project.clips.map((c: {clipId: string}) => c.clipId);
    expect(ids).toEqual([
      'with-sound',
      'without-sound',
      'without-haptics',
      'trimmed',
      'short',
      'long',
    ]);
    const length = async (clipId: string) => {
      const clip = await ask(first, 'get_clip', {clipId});
      const {amplitude} = JSON.parse(clip.haptic).signals.continuous.envelopes;
      return amplitude[amplitude.length - 1].time;
    };
    expect(await length('short')).toBe(0.05);
    expect(await length('long')).toBe(30);
    expect(await length('trimmed')).toBe(1);
    expect(await ask(first, 'get_clip', {clipId: 'without-haptics'})).toEqual({
      clipId: 'without-haptics',
      haptic: null,
    });
    expect(
      (await ask(first, 'get_audio', {clipId: 'with-sound'})).audio,
    ).toMatch(/^data:audio/);
    expect(
      (await ask(first, 'get_audio', {clipId: 'without-sound'})).audio,
    ).toBeNull();
    for (const clipId of ids.filter((id: string) => id !== 'without-haptics')) {
      expect((await ask(first, 'get_ahap', {clipId})).ahap).not.toBeNull();
      expect((await ask(first, 'get_android', {clipId})).data).not.toBeNull();
    }

    let told = next(second, 'current_clip');
    expect(await desktop.command('select', {clipId: 'long'})).toMatchObject({
      status: 200,
    });
    expect(await told).toEqual({currentClipId: 'long'});

    const picked: unknown[] = [];
    second.on('current_clip', res => picked.push(res));
    told = next(second, 'current_clip');
    first.emit('set_current_clip', {clipId: 'with-sound'});
    await told;
    await ask(second, 'metadata');
    expect(picked).toEqual([{currentClipId: 'with-sound'}]);

    let update = next(first, 'clip_update');
    await desktop.command('edit', {amplitude: 0.25});
    const edited = JSON.parse((await update).haptic);
    expect(edited.signals.continuous.envelopes.amplitude[0].amplitude).toBe(
      0.25,
    );

    update = next(first, 'clip_update');
    await desktop.command('trim', {trimAt: 0.5});
    expect(await update).toMatchObject({clipId: 'with-sound', trimAt: 0.5});
    update = next(first, 'clip_update');
    await desktop.command('trim', {trimAt: null});
    expect(await update).not.toHaveProperty('trimAt');

    expect(await desktop.command('state')).toMatchObject({
      running: true,
      currentClipId: 'with-sound',
      devices: [
        {deviceId: 'first', status: 'active'},
        {deviceId: 'second', status: 'active'},
      ],
    });

    const gone = next(first, 'disconnect');
    await desktop.command('stop');
    await gone;
    expect(await desktop.command('state')).toMatchObject({
      running: false,
      devices: [],
    });
    await desktop.command('start');
    // Paired before, so no code is asked for
    await next(phone(desktop.port, 'first'), 'auth_granted');

    expect((await desktop.command('select', {clipId: 'nope'})).status).toBe(400);
    expect((await desktop.command('unknown')).status).toBe(404);
    await stop(desktop);
    expect(tmpFolders()).toEqual(before);
  });

  it('pairs two phones that both wait with the same code', async () => {
    desktop = await start();
    const both = ['first', 'second'].map(id => phone(desktop.port, id));
    await Promise.all(both.map(socket => next(socket, 'auth_required')));
    for (const socket of both) {
      expect(await ask(socket, 'auth_request', {authCode: CODE})).toEqual({
        status: 'ok',
      });
    }
  });

  it('runs commands sent at once one after the other', async () => {
    desktop = await start();
    await desktop.command('stop');
    const answers = await Promise.all([
      desktop.command('start'),
      desktop.command('start'),
    ]);
    expect(answers.map(a => a.status)).toEqual([200, 200]);
    await paired(desktop.port, 'first');
  });

  it('can answer like an older desktop', async () => {
    desktop = await start(['--older']);
    const first = await paired(desktop.port, 'first');
    const second = await paired(desktop.port, 'second');
    const got: [string, any][][] = [[], []];
    [first, second].forEach((socket, i) =>
      socket.onAny((event, payload) => got[i].push([event, payload])),
    );
    // Both phones have all the server sent once the reply to one last request has
    // reached them. One request only: its reply goes to both, and a second one
    // would leave a reply behind that ends the next wait too early.
    const received = async (event: string) => {
      const replies = [first, second].map(socket => next(socket, 'metadata'));
      first.emit('metadata');
      await Promise.all(replies);
      return got.map(messages => {
        const found = messages.filter(([name]) => name === event);
        messages.length = 0;
        return found.map(([, payload]) => payload);
      });
    };

    // An older desktop sends every reply to all paired phones
    for (const [event, args] of [
      ['get_clip', {clipId: 'trimmed'}],
      ['get_current_clip', undefined],
      ['current_project', undefined],
      ['get_audio', {clipId: 'with-sound'}],
      ['get_ahap', {clipId: 'short'}],
      ['get_android', {clipId: 'short'}],
    ] as const) {
      await ask(first, event, args);
      const [mine, theirs] = await received(event);
      expect(mine).toHaveLength(1);
      expect(theirs).toEqual(mine);
      expect(mine[0]).not.toHaveProperty('protocol');
      expect(mine[0]).not.toHaveProperty('trimAt');
    }
    expect(await ask(first, 'get_clip', {clipId: 'without-haptics'})).toEqual(
      {},
    );
    await received('get_clip');

    first.emit('set_current_clip', {clipId: 'long'});
    const picked = [{currentClipId: 'long'}];
    expect(await received('current_clip')).toEqual([picked, picked]);

    // An edit reaches each phone once, and a trim is not announced
    await desktop.command('edit', {amplitude: 0.25});
    const edits = await received('clip_update');
    expect(edits.map(updates => updates.length)).toEqual([1, 1]);
    await desktop.command('trim', {trimAt: 2});
    expect(await received('clip_update')).toEqual([[], []]);
  });

  it.each(['--port', '--control-port'])(
    'exits with a message when the %s is taken',
    async option => {
      const taken = await listen();
      const {port} = taken.address() as {port: number};
      const ports = {
        '--port': `${await freePort()}`,
        '--control-port': `${await freePort()}`,
        [option]: `${port}`,
      };
      const second = run([...Object.entries(ports).flat(), '--code', CODE]);
      expect(await second.exited).toBe(1);
      expect(second.output()).toContain(`port ${port} is taken`);
      taken.close();
    },
  );

  it('asks for a port and a code', async () => {
    const bare = run([]);
    expect(await bare.exited).toBe(1);
    expect(bare.output()).toContain('usage:');
  });
});
