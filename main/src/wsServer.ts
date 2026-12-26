/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import os from 'os';
import {Server, Socket} from 'socket.io';
import dgram from 'dgram';
import {isEmpty, isNil, pick} from 'lodash';
import {createServer, Server as HttpServer} from 'http';
import {v4 as uuidv4} from 'uuid';
import {getPwleControlPoints} from './hapticsSdk';

import Logger from './common/logger';
import Constants from './common/constants';
import Project from './common/project';
import {setCurrentClip} from './actions/project';
import MainApplication from './application';
import Configs from './common/configs';
import {
  generateRandomDigits,
  getAppVersion,
  sanitizedEnvelopes,
} from './common/utils';
// @oss-disable
import {
  ahapMessage,
  androidMessage,
  audioMessage,
  clipMessage,
  projectMessage,
  readRequest,
  speaksProtocol2,
} from './wsClipPayload';

const singletonEnforcer = Symbol('singletonEnforcer');

export interface DeviceInfo {
  deviceId: string;
  name: string;
  model: string;
  version: string;
  packagedVersion?: string;
  upgradeNeeded?: boolean;
  status?: string;
}

export interface SocketClientInfo {
  client: Socket;
  info: DeviceInfo;
}

export type ClientStatus = 'disconnected' | 'connecting' | 'active' | 'unknown';

export default class WSServer {
  private static singleton: WSServer;

  private io!: Server;

  private httpServer!: HttpServer;

  private udpClient!: dgram.Socket;

  private ioClients: {[deviceId: string]: SocketClientInfo} = {};

  private roomId: string;

  private authCode!: string | undefined;

  private authCodeExpriresAt!: number | undefined;

  private advertisingInterval!: ReturnType<typeof setInterval>;

  private authCodeTimeout!: ReturnType<typeof setTimeout>;

  private isStopping = false;

  /**
   * Starts the UDP advertising that allows Studio to be discvered by HMD
   * Starts the Webscoket server
   */
  public start(): void {
    this.isStopping = false;
    this.setupUdpAdvertising();
    this.setupWSServer();
  }

  /**
   * Stops the UDP advertising
   * Disconnects connected clients and stops the Websocket server.
   * Resolves once the server has fully closed.
   */
  public async stop(): Promise<void> {
    // Set before disconnecting clients: each client's disconnect handler calls
    // startUdpAdvertising(), which would otherwise re-create the advertising
    // interval we are tearing down here.
    this.isStopping = true;
    clearTimeout(this.authCodeTimeout);
    clearInterval(this.advertisingInterval);
    this.disconnectAllClients();
    await this.closeWSServer();
  }

  public getIoClient(id: string): Socket | undefined {
    return this.ioClients[id]?.client;
  }

  /**
   * Emit an event to a specific client (HMD)
   */
  public emit<T = Record<string, unknown>>(
    deviceId: string,
    event: string,
    payload?: T,
  ): void {
    const client = this.ioClients[deviceId]?.client;
    if (client && client.connected) {
      Logger.debug(`Emitting websocket event: ${event}`);
      client.emit(event, payload || {});
    }
  }

  /**
   * Emit an event to a specific room
   */
  public sendToRoom<T = Record<string, unknown>>(
    event: string,
    payload?: T,
    room?: string,
  ): void {
    if (this.io) {
      const roomToSend = room || this.roomId;
      Logger.debug(`Sending websocket event ${event} to room ${roomToSend}.`);
      this.io.to(roomToSend).emit(event, payload || {});
    }
  }

  /**
   * Sends a message with the current project info
   * */
  public sendCurrentProject(): void {
    this.sendToRoom('current_project', projectMessage());
  }

  /**
   * Sends the current clip id
   * */
  public sendCurrentClip(): void {
    const currentClipId = Project.instance.getCurrentClip()?.clipId || '';
    this.sendToRoom('current_clip', {currentClipId});
  }

  /**
   * Sends an update message when the clip changes, to each paired device in the
   * form it reads
   * @param onlyProtocol2 for a change that older apps are not told about
   */
  public sendClipUpdate(clipId?: string, onlyProtocol2 = false): void {
    const clip = clipId
      ? Project.instance.getClipById(clipId)
      : Project.instance.getCurrentClip();
    const id = clipId || clip?.clipId || '';
    const paired = this.io?.sockets.adapter.rooms.get(this.roomId) ?? [];
    for (const socketId of Array.from(paired)) {
      const client = this.io.sockets.sockets.get(socketId);
      if (client && (!onlyProtocol2 || speaksProtocol2(client))) {
        this.reply(
          client,
          'clip_update',
          clipMessage(id, clip, speaksProtocol2(client)),
        );
      }
    }
  }

  /**
   * Notifies the socket that the project was closed
   * */
  public sendProjectClose(): void {
    this.sendToRoom('project_close');
  }

  /**
   * Generates a new auth code and start the workflow to renew it periodically
   */
  public runAuthorizationWorkflow(): void {
    clearTimeout(this.authCodeTimeout);
    // Run authorizazion only if the pairing code is required
    if (Constants.WS.REQUIRE_PAIRING_CODE) {
      this.authCode = generateRandomDigits();
      this.authCodeExpriresAt = Date.now() + Constants.WS.AUTH_CODE_VALIDITY;
      this.sendAuthCode();
      Logger.debug('runAuthorizationWorkflow', this.authCode);
      this.authCodeTimeout = setTimeout(() => {
        this.runAuthorizationWorkflow();
      }, Constants.WS.AUTH_CODE_VALIDITY);
    }
  }

  public getDevicesInfo(): {[deviceId: string]: DeviceInfo} {
    const result: {[deviceId: string]: DeviceInfo} = {};
    // eslint-disable-next-line no-restricted-syntax
    for (const deviceId of Object.keys(this.ioClients)) {
      result[deviceId] = this.getDeviceInfo(deviceId);
    }

    Logger.debug('getDevicesInfo', result);
    return result;
  }

  public getDeviceInfo(deviceId: string): DeviceInfo {
    const {info} = this.ioClients[deviceId];

    const deviceInfo = {
      ...info,
      status: this.getClientStatus(deviceId),
    };
    return deviceInfo;
  }

  public disconnectClient(deviceId: string): void {
    const {client} = this.ioClients[deviceId];
    client?.disconnect();
  }

  /**
   * Gracefully disconnects every connected client
   */
  public disconnectAllClients(): void {
    // eslint-disable-next-line no-restricted-syntax
    for (const deviceId of Object.keys(this.ioClients)) {
      this.ioClients[deviceId]?.client?.disconnect();
    }
  }

  public getRoomId(): string {
    return this.roomId;
  }

  public startUdpAdvertising(): void {
    if (this.isStopping) {
      return;
    }
    clearInterval(this.advertisingInterval);
    this.advertisingInterval = setInterval(() => {
      this.broadcastMessage();
    }, Constants.UDP.ADVERTISING_TIMEOUT);
  }

  public stopUdpAdvertising(): void {
    Logger.debug('Stopped UDP broadcasting');
    clearInterval(this.advertisingInterval);
  }

  constructor(enforcer: symbol) {
    if (enforcer !== singletonEnforcer) {
      throw new Error('Cannot construct singleton');
    }
    // Set up unique room ID
    this.roomId = uuidv4();
  }

  static get instance(): WSServer {
    if (!WSServer.singleton) {
      WSServer.singleton = new WSServer(singletonEnforcer);
    }
    return WSServer.singleton;
  }

  private getClientStatus(deviceId: string): ClientStatus {
    const {client} = this.ioClients[deviceId];

    if (isNil(client)) {
      return 'disconnected';
    }

    if (client.connected) {
      return Configs.instance.isDeviceKnown(deviceId) ? 'active' : 'connecting';
    }

    return 'unknown';
  }

  private stopAuthorizationWorkflow() {
    Logger.debug('Stopping Authorization handler');
    clearTimeout(this.authCodeTimeout);
    this.authCode = undefined;
    this.authCodeExpriresAt = undefined;
  }

  private sendAuthCode() {
    MainApplication.instance.sendToUI('ws_auth_code', {
      authCode: this.authCode,
      expiresAt: this.authCodeExpriresAt,
    });
  }

  private setupUdpAdvertising(): void {
    try {
      this.udpClient = dgram.createSocket({
        type: 'udp4',
        reuseAddr: true,
      });
      this.udpClient.bind(Constants.UDP.ADVERTISING_PORT);

      this.udpClient.on('error', e => {
        Logger.error(e.message);
      });

      this.udpClient.on('listening', () => {
        Logger.debug('UDP communication started');
        this.udpClient.setBroadcast(true);
        this.udpClient.setMulticastTTL(128);
        this.startUdpAdvertising();
      });
    } catch (error) {
      const err = error as Error;
      const message = 'Error setupping UDP communication';
      Logger.error(message);
      MainApplication.instance.sendToUI('error', {status: 'error', message});
      Logger.logError(err);
    }
  }

  private broadcastMessage(): void {
    const options = {hostname: os.hostname(), port: Constants.WS.PORT};
    const message = JSON.stringify(options);
    this.udpClient?.send(
      message,
      0,
      message.length,
      Constants.UDP.ADVERTISING_PORT,
      Constants.UDP.BROADCAST_ADDRESS,
    );
    Logger.silly('Broadcasted UDP message..');
  }

  private closeWSServer(): Promise<void> {
    return new Promise<void>(resolve => {
      if (!this.io) {
        resolve();
        return;
      }
      // io.close() disconnects all clients and closes the underlying HTTP
      // server. The callback fires once every connection is closed, ensuring
      // pending frames are flushed before we resolve.
      this.io.close(() => {
        resolve();
      });
    });
  }

  private setupWSServer(): void {
    try {
      this.httpServer = createServer();
      this.io = new Server(this.httpServer, {
        path: Constants.WS.PATH,
        pingInterval: 5000,
        maxHttpBufferSize: Constants.WS.MAX_HTTP_BUFFER_SIZE,
      });
      this.io.on('connection', (client: Socket) => {
        const {handshake} = client;
        const {query} = handshake;
        const {deviceId = ''} = query as unknown as DeviceInfo;
        const pingSocket = query.ping && query.ping === 'True';

        Logger.debug('queryParams', query);
        Logger.debug(
          `Client connected with socket id ${client.id} and deviceId ${deviceId}`,
        );

        // when a device connects, stop the advertising only if the device panel is closed
        if (!pingSocket || !MainApplication.instance.getDevicePanelOpen()) {
          this.stopUdpAdvertising();
        }

        if (isEmpty(deviceId)) {
          Logger.warn('Missing device identifier in socket connection');
          client.disconnect();
          return;
        }

        // Ping request from the HMD to check if the usb connection is live, can be disconnected with away
        if (pingSocket) {
          client.disconnect();
          return;
        }

        client.on('error', (e: unknown) => {
          // Whatever a phone sent, which may not even turn into a string
          const message = (e as {message?: unknown} | null | undefined)?.message;
          Logger.error(
            typeof message === 'string' ? message : 'Error from a client',
          );
        });
        client.on('disconnect', () => {
          Logger.debug(`Client with id ${client.id} disconnected`);
          // remove the client from the room
          client?.leave(this.roomId);
          client?.removeAllListeners();
          this.startUdpAdvertising();
          // A later connection of the same device keeps its entry
          if (this.ioClients[deviceId]?.client === client) {
            delete this.ioClients[deviceId];
          }
          // Send devices connetion status to the UI
          MainApplication.instance.sendToUI(
            'devices_status',
            this.getDevicesInfo(),
          );
        });

        const info = pick(query as unknown as DeviceInfo, [
          'model',
          'name',
          'deviceId',
          'version',
        ]);
        this.ioClients[deviceId] = {client, info};

        // if the device is already known, just setup the messages callbacks
        // or if the pairing code is not required, just grant access
        if (
          Configs.instance.isDeviceKnown(deviceId) ||
          !Constants.WS.REQUIRE_PAIRING_CODE
        ) {
          this.bindCallbacks(deviceId);

          this.emit(deviceId, 'auth_granted');
        } else {
          // if the device is unknown, generate a random code
          // then show that code on studio desktop and send a request to the HMD to open a prompt to insert the code
          this.bindAuthCallbacks(deviceId);

          // if the auth code has been already generated from the onboarding flow, do not generate a new one
          if (isEmpty(this.authCode)) {
            this.runAuthorizationWorkflow();
          } else {
            this.sendAuthCode();
          }
          this.emit(deviceId, 'auth_required');
          MainApplication.instance.sendToUI('device_auth_request', {deviceId});
        }

        // Send devices connetion status to the UI
        MainApplication.instance.sendToUI(
          'devices_status',
          this.getDevicesInfo(),
        );
      });
      this.io.on('error', (e: Error) => {
        Logger.error(e.message);
      });
      this.httpServer.on('error', (e: NodeJS.ErrnoException) => {
        if (e.code === 'EADDRINUSE') {
          Logger.error('Error starting WebSocket server: ', e.message);
          const message = `Error starting WebSocket server. Please make sure you don't have any other applications \
            running on port ${Constants.WS.PORT} and restart the application.`;
          MainApplication.instance.sendToUI('error', {
            status: 'error',
            message,
          });
        } else {
          Logger.logError(e);
        }
      });
      this.httpServer.listen(Constants.WS.PORT, Constants.WS.HOST);
    } catch (error) {
      Logger.logError(error as Error);
    }
  }

  private bindAuthCallbacks(deviceId: string): void {
    const entry = this.ioClients[deviceId];
    const client = entry?.client;

    if (isNil(client)) {
      Logger.warn('Missing websocket client');
      return;
    }

    client.on('auth_request', (args: unknown) => {
      const {authCode} = readRequest(args);
      let status = 'error';
      if (authCode === this.authCode && deviceId) {
        status = 'ok';

        // Stop the authorization workflow
        this.stopAuthorizationWorkflow();

        // bind the default messages callbacks to the connection that paired,
        // which need not be the latest of this device
        this.ioClients[deviceId] = entry;
        this.bindCallbacks(deviceId);

        // Send devices connetion status to the UI
        MainApplication.instance.sendToUI(
          'devices_status',
          this.getDevicesInfo(),
        );
      }
      client.emit('auth_request', {status});
    });
  }

  private bindCallbacks(deviceId: string): void {
    const {client} = this.ioClients[deviceId];

    if (isNil(client)) {
      Logger.warn('Missing websocket client');
      return;
    }
    // @oss-disable
    // @oss-disable
      // @oss-disable
    // @oss-disable

    // Add the current device id to the list of known devices
    Configs.instance.addDeviceToKnownList(deviceId);

    // Add the client to the room
    void client.join(this.roomId);

    const isNew = speaksProtocol2(client);

    client.on('metadata', () => {
      this.reply(client, 'metadata', {
        version: getAppVersion(),
      });
    });

    // Clips callbacks

    client.on('get_clip', (args: unknown) => {
      const {clipId} = readRequest(args);
      const clip = Project.instance.getClipById(clipId);
      this.reply(client, 'get_clip', clipMessage(clipId, clip, isNew));
    });

    client.on('get_current_clip', () => {
      const clip = Project.instance.getCurrentClip();
      const message = clipMessage(clip?.clipId ?? '', clip, isNew);
      this.reply(client, 'get_current_clip', message);
    });

    client.on('set_current_clip', (args: unknown) => {
      const {clipId} = readRequest(args);
      if (!clipId) return;
      Logger.debug('set_current_clip', clipId);
      setCurrentClip(clipId);
      // The phones hear it from here: the window does not report a phone's pick
      if (Project.instance.getCurrentClip()?.clipId === clipId) {
        this.sendCurrentClip();
      }
      MainApplication.instance.sendToUI('set_current_clip', {clipId});
    });

    // Project callbacks

    client.on('current_project', () => {
      this.reply(client, 'current_project', projectMessage());
    });

    // Assets callbacks

    client.on('get_audio', async (args: unknown) => {
      const {clipId, binary} = readRequest(args);
      const event = binary ? 'get_audio_binary' : 'get_audio';
      this.reply(client, event, await audioMessage(clipId, binary));
    });

    client.on('get_ahap', (args: unknown) => {
      const request = readRequest(args);
      const clip = Project.instance.getClipById(request.clipId);
      const message = ahapMessage(clip, request, isNew);
      if (message) this.reply(client, 'get_ahap', message);
    });

    client.on(
      'get_android',
      (args: unknown) => {
        const request = readRequest(args);
        const clip = Project.instance.getClipById(request.clipId);
        const message = androidMessage(clip, request, isNew);
        if (message) this.reply(client, 'get_android', message);
      },
    );

    client.on('get_android_pwle', (args: {clipId: string; gain?: number}) => {
      const {clipId = '', gain} = args;
      const clip = Project.instance.getClipById(clipId);
      if (clip) {
        const {haptic} = clip;
        if (haptic) {
          const data = sanitizedEnvelopes(haptic);
          if (data) {
            try {
              const pwleData = getPwleControlPoints(data, gain);
              this.sendToRoom('get_android_pwle', {clipId, data: pwleData});
            } catch (error) {
              Logger.logError(error as Error);
            }
          }
        }
      }
    });
  }

  /** Answers the device that asked, and no other */
  private reply(client: Socket, event: string, payload: object): void {
    Logger.debug(`Emitting websocket event: ${event}`);
    client.emit(event, payload);
  }
}
