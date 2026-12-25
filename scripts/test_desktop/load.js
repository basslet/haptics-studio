/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

// Loads the desktop's TypeScript into plain Node. What needs Electron, a window or
// the network around it is replaced, as the unit tests do; everything else is real.

const fs = require('fs');
const Module = require('module');
const path = require('path');
const ts = require('typescript');

const root = path.join(__dirname, '..', '..');

function compileTypeScript() {
  require.extensions['.ts'] = (module, filename) => {
    const {outputText} = ts.transpileModule(fs.readFileSync(filename, 'utf8'), {
      fileName: filename,
      compilerOptions: {
        module: ts.ModuleKind.CommonJS,
        target: ts.ScriptTarget.ES2022,
        esModuleInterop: true,
        experimentalDecorators: true,
      },
    });
    module._compile(outputText, filename);
  };
}

function replaceModules(stubs) {
  const load = Module._load;
  Module._load = function (request, ...rest) {
    const name = /\/(application|logger)$/.exec(request)?.[1] ?? request;
    return name in stubs ? stubs[name] : load.call(this, request, ...rest);
  };
}

/** What stands in for Electron, the window, the network and the log */
function stubs(folder, fail, handlers, invoke) {
  const {version} = require(path.join(root, 'package.json'));
  const quiet = () => {};
  const window = {
    sendToUI: (action, payload) => {
      if (action === 'error') fail(payload.message);
      // The window shows the clip a phone picked, and reports that back
      if (action === 'set_current_clip') {
        setImmediate(() => invoke(action, payload));
      }
    },
    getDevicePanelOpen: () => false,
    reloadMenuItems: quiet,
  };
  const platform = process.platform === 'win32' ? 'win' : 'mac';
  const napi = require(
    path.join(root, 'native/bin', platform, 'development/HapticsSDK.node'),
  );
  const module = exports => ({__esModule: true, default: exports});
  return {
    electron: {
      app: {getPath: () => folder, getVersion: () => version},
      ipcMain: {
        handle: (channel, handler) => handlers.set(channel, handler),
        on: quiet,
      },
    },
    // Announces nothing
    dgram: {
      createSocket: () => ({bind: quiet, on: quiet, send: quiet}),
    },
    application: module({instance: window, HapticsSdkNapi: napi}),
    logger: module({
      debug: quiet,
      silly: quiet,
      info: quiet,
      warn: message => console.warn(message),
      error: message => console.error(message),
      logError: error => console.error(error.message),
    }),
  };
}

/**
 * @param folder where everything the desktop writes goes
 * @param fail called with what stops the desktop from serving
 * @returns the real server and project, and `invoke` for the window's requests
 */
function loadDesktop(folder, fail) {
  const handlers = new Map();
  const invoke = async (channel, args) => {
    const result = await handlers.get(channel)({}, args);
    if (result.status !== 'ok') throw new Error(result.message);
  };
  replaceModules(stubs(folder, fail, handlers, invoke));
  compileTypeScript();

  const source = file => require(path.join(root, 'main/src', file));
  const Constants = source('common/constants').default;
  const Configs = source('common/configs').default;
  const Project = source('common/project').default;
  const server = source('wsServer').default.instance;
  const crud = source('listeners/clips/clipCrud');
  crud.setCurrentClip();
  crud.updateTrimMarker();
  source('listeners/clips/clipAudio').hapticUpdate();

  // Not the user's settings: no device is known, and what is saved stays in the folder
  const configFilePath = path.join(folder, 'configs.json');
  fs.writeFileSync(configFilePath, '{}');
  Configs.instance.configs = {
    knownDevices: [],
    currentProject: {},
    app: {configFilePath, tmpPath: folder},
  };
  return {Constants, Project, server, invoke};
}

module.exports = {loadDesktop};
