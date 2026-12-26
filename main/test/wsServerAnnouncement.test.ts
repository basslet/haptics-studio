/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

/* eslint-disable @typescript-eslint/no-unsafe-assignment */
import type dgram from 'dgram';
import {io, Socket} from 'socket.io-client';

import Constants from '../src/common/constants';
import Configs from '../src/common/configs';
import MainApplication from '../src/application';
import WSServer from '../src/wsServer';
import Logger from '../src/common/logger';
import {freePort} from './ports';
import dgramMock from './mocks/dgram';

const {createSocket} = jest.requireActual<typeof dgram>('node:dgram');

jest.setTimeout(30000);

const sleep = (ms: number) => new Promise(resolve => setTimeout(resolve, ms));

describe('the announcement of the desktop', () => {
  const sockets: Socket[] = [];
  let listener: dgram.Socket;
  let heard: string[] = [];

  /** Whether an announcement arrives, waited for no longer than 5 s */
  const another = async (): Promise<boolean> => {
    heard = [];
    for (let i = 0; i < 500 && heard.length === 0; i++) await sleep(10);
    return heard.length > 0;
  };

  const phone = async (query: Record<string, string>): Promise<Socket> => {
    const socket = io(`ws://127.0.0.1:${Constants.WS.PORT}`, {
      path: Constants.WS.PATH,
      query,
      forceNew: true,
      reconnection: false,
    });
    sockets.push(socket);
    await new Promise<void>(resolve => socket.on('connect', () => resolve()));
    return socket;
  };

  beforeAll(async () => {
    Constants.WS.PORT = await freePort();
    Constants.UDP.ADVERTISING_TIMEOUT = 20;
    Constants.UDP.BROADCAST_ADDRESS = '127.0.0.1';
    listener = createSocket('udp4');
    listener.on('message', message => heard.push(message.toString()));
    await new Promise<void>(resolve => listener.bind(0, resolve));
    Constants.UDP.ADVERTISING_PORT = listener.address().port;
  });

  afterAll(async () => {
    sockets.forEach(socket => socket.disconnect());
    await WSServer.instance.stop();
    listener.close();
  });

  beforeEach(() => {
    // `dgram` is a mock in every test: here it makes a real socket, so that the
    // announcement arrives at the listener. It sends from a port of the system's
    // choice, as the listener has the announcement's port.
    dgramMock.createSocket.mockImplementation((options: dgram.SocketOptions) => {
      const socket = createSocket(options);
      const bind = socket.bind.bind(socket);
      socket.bind = () => bind(0);
      return socket;
    });
    jest.spyOn(Configs.instance, 'isDeviceKnown').mockReturnValue(true);
    jest.spyOn(Configs.instance, 'addDeviceToKnownList').mockReturnValue();
    jest.spyOn(MainApplication.instance, 'sendToUI').mockReturnValue();
  });

  it('starts although another program holds its port', async () => {
    // The listener holds the port, and the desktop's socket binds it for real
    dgramMock.createSocket.mockImplementation(createSocket);
    const error = jest.spyOn(Logger, 'error');

    WSServer.instance.start();

    expect(await another()).toBe(true);
    expect(error).toHaveBeenCalledWith(expect.stringContaining('EADDRINUSE'));
    await WSServer.instance.stop();
  });

  it('goes on with a phone connected, and stops with the server', async () => {
    WSServer.instance.start();
    expect(await another()).toBe(true);

    await phone({deviceId: 'first'});
    // Past the announcements that left before the phone connected
    await sleep(100);
    expect(await another()).toBe(true);
    expect(JSON.parse(heard[0])).toEqual({
      hostname: expect.any(String),
      port: Constants.WS.PORT,
    });

    // A check of the USB connection, which the server ends at once
    const ping = await phone({deviceId: 'first', ping: 'True'});
    ping.disconnect();
    await sleep(100);
    expect(await another()).toBe(true);

    await WSServer.instance.stop();
    await sleep(100);
    heard = [];
    await sleep(300);
    expect(heard).toEqual([]);
  });
});
