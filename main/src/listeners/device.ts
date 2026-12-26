/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import os from 'os';
import {IpcInvokeChannel} from '../../../shared';
import Constants from '../common/constants';
import {phoneAddresses} from '../common/network';
import {createIPCHandler} from './ipcHandlerUtils';
import MainApplication from '../application';
import WSServer from '../wsServer';

function disconnectDevice(): void {
  createIPCHandler<{deviceId: string}>(
    IpcInvokeChannel.DisconnectDevice,
    args => {
      if (args.deviceId) {
        WSServer.instance.disconnectClient(args.deviceId);
      }
    },
  );
}

function requestAuthorizationCode(): void {
  createIPCHandler<void>(IpcInvokeChannel.WsAuthCodeRequest, () => {
    WSServer.instance.runAuthorizationWorkflow();
  });
}

function requestDevicesStatus(): void {
  createIPCHandler<void>(IpcInvokeChannel.DevicesStatusRequest, () => {
    const info = WSServer.instance.getDevicesInfo();
    MainApplication.instance.sendToUI('devices_status', info);
    return {payload: info};
  });
}

function requestNetworkAddresses(): void {
  createIPCHandler<void, {addresses: string[]}>(
    IpcInvokeChannel.NetworkAddresses,
    () => ({
      payload: {
        addresses: phoneAddresses(os.networkInterfaces(), Constants.WS.PORT),
      },
    }),
  );
}

function toggleDevicePanel(): void {
  createIPCHandler<{open: boolean}>(
    IpcInvokeChannel.ToggleDevicePanel,
    ({open}) => {
      if (open) {
        WSServer.instance.startUdpAdvertising();
      }
    },
  );
}

/**
 * Bind IPC messages
 */
export default function (): void {
  disconnectDevice();
  requestAuthorizationCode();
  requestDevicesStatus();
  requestNetworkAddresses();
  toggleDevicePanel();
}
