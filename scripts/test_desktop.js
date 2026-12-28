/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

// The desktop's server and project code without a window, for tests of the phone apps.
// How to use it: main/README.md

const fs = require('fs');
const http = require('http');
const net = require('net');
const os = require('os');
const path = require('path');
const {parseArgs} = require('util');

const {loadDesktop} = require('./test_desktop/load');
const {sampleProject} = require('./test_desktop/project');

const USAGE =
  'usage: node scripts/test_desktop.js --port <n> --code <4 digits> [--control-port <n>] [--older]';
const HOST = '127.0.0.1';

function fail(message) {
  console.error(message);
  process.exit(1);
}

function readOptions() {
  const {values} = parseArgs({
    options: {
      port: {type: 'string'},
      code: {type: 'string'},
      'control-port': {type: 'string'},
      older: {type: 'boolean', default: false},
    },
  });
  const port = Number(values.port);
  const controlPort = Number(values['control-port'] ?? port + 1);
  const valid = n => Number.isInteger(n) && n > 0 && n < 65536;
  if (!valid(port) || !valid(controlPort) || !/^\d{4}$/.test(values.code)) {
    fail(USAGE);
  }
  return {port, controlPort, code: values.code, older: values.older};
}

// Listening on loopback succeeds beside a server on all interfaces, so ask first
const isTaken = port =>
  new Promise(resolve => {
    const probe = net.connect({port, host: HOST}, () => {
      probe.destroy();
      resolve(true);
    });
    probe.on('error', () => resolve(false));
  });

/** Makes the server answer as one that knows nothing of `protocol=2` */
function actOlder(server) {
  const send = server.sendToRoom.bind(server);
  server.sendToRoom = (event, payload, room) => {
    const {protocol, hostname, ...rest} = payload ?? {};
    send(event, event === 'current_project' ? rest : payload, room);
  };
  const reply = server.reply.bind(server);
  server.reply = (client, event, payload) =>
    // `clip_update` is already sent once for each device
    event === 'clip_update'
      ? reply(client, event, payload)
      : server.sendToRoom(event, payload);
}

async function startServer(server, {port, older}) {
  if (await isTaken(port)) fail(`port ${port} is taken`);
  server.start();
  if (older) {
    server.io.use((socket, next) => {
      delete socket.handshake.query.protocol;
      next();
    });
  }
  await new Promise(resolve => server.httpServer.once('listening', resolve));
}

/** What a developer does at the desktop, each through the handler the window calls */
function commands(desktop, server, options) {
  const {Project, invoke} = desktop;
  let running = true;
  const current = () => Project.instance.getCurrentClip()?.clipId ?? '';
  const clip = id => {
    const found = Project.instance.getClipById(id ?? current());
    if (!found) throw new RangeError(`no clip ${id}`);
    return found;
  };
  return {
    'POST /select': ({clipId}) =>
      invoke('set_current_clip', {clipId: clip(clipId).clipId}),
    'POST /edit': ({clipId, amplitude = 0.5}) => {
      const {clipId: id, haptic} = clip(clipId);
      const edited = structuredClone(haptic);
      for (const point of edited.signals.continuous.envelopes.amplitude) {
        point.amplitude = amplitude;
      }
      return invoke('haptic_update', {clipId: id, haptic: edited});
    },
    'POST /trim': ({clipId, trimAt}) =>
      invoke('update_trim', {
        clipId: clip(clipId).clipId,
        trim: trimAt ?? undefined,
      }),
    'POST /stop': async () => {
      if (running) await server.stop();
      running = false;
    },
    'POST /start': async () => {
      if (!running) await startServer(server, options);
      running = true;
    },
    'GET /state': () => ({
      running,
      older: options.older,
      currentClipId: current(),
      devices: Object.values(server.getDevicesInfo()),
    }),
  };
}

function controlServer(handlers) {
  // One command at a time: two starts at once would both listen
  let last = Promise.resolve();
  const inTurn = command => {
    const result = last.then(command);
    last = result.catch(() => {});
    return result;
  };
  return http.createServer(async (request, response) => {
    const answer = (status, body) => {
      response.writeHead(status, {'Content-Type': 'application/json'});
      response.end(JSON.stringify(body));
    };
    const handler = handlers[`${request.method} ${request.url}`];
    if (!handler) return answer(404, {error: 'no such command'});
    try {
      let body = '';
      for await (const chunk of request) body += chunk;
      const args = body ? JSON.parse(body) : {};
      const result = await inTurn(() => handler(args));
      answer(200, result ?? {});
    } catch (error) {
      answer(400, {error: error.message});
    }
  });
}

async function main() {
  const options = readOptions();
  const {port, controlPort, code} = options;
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'haptics-test-desktop-'));
  process.on('exit', () => fs.rmSync(folder, {recursive: true, force: true}));
  for (const signal of ['SIGINT', 'SIGTERM', 'SIGHUP']) {
    process.on(signal, () => process.exit(0));
  }

  const desktop = loadDesktop(folder, fail);
  const {Constants, Project, server} = desktop;
  Constants.WS.PORT = port;
  Constants.WS.HOST = HOST;
  // The code is fixed: it neither expires nor is used up by a pairing
  server.stopAuthorizationWorkflow = () => {};
  server.runAuthorizationWorkflow = () => {
    server.authCode = code;
  };
  Project.instance.loadContent(sampleProject(folder));
  if (options.older) actOlder(server);

  if (await isTaken(controlPort)) fail(`port ${controlPort} is taken`);
  await startServer(server, options);
  const control = controlServer(commands(desktop, server, options));
  control.on('error', error => fail(error.message));
  control.listen(controlPort, HOST, () =>
    console.log(
      `ready: phones ws://${HOST}:${port}${Constants.WS.PATH}, commands http://${HOST}:${controlPort}, code ${code}`,
    ),
  );
}

main().catch(error => fail(error.stack));
