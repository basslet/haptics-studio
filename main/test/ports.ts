/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import {createServer, Server} from 'net';

export const listen = (port = 0): Promise<Server> =>
  new Promise((resolve, reject) => {
    const server = createServer();
    server.on('error', reject);
    server.listen(port, () => resolve(server));
  });

// Below the ports a system gives to outgoing connections: one of those can be
// taken again before the server that is started next listens on it.
let nextPort = 20000 + Math.floor(Math.random() * 10000);

export const freePort = async (): Promise<number> => {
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
