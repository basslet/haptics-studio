/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import React from 'react';
import {act} from 'react-dom/test-utils';

import {render, cleanup} from '../../../../test-utils';
import {mockHapticsStudioBridge} from '../../../../__mocks__/hapticsStudioBridge';
import {Device, DeviceConnectionStatus} from '../../../../state/types';
import DevicePanel from './DevicePanel';

const paired: Device = {
  deviceId: '1',
  status: DeviceConnectionStatus.Active,
  name: 'Phone',
  model: 'Phone',
  version: '1.0',
};

describe('<DevicePanel />', () => {
  afterEach(cleanup);

  it.each([
    ['no device', {}],
    ['a paired device', {[paired.deviceId]: paired}],
  ])('shows the address with %s', async (_, devices) => {
    mockHapticsStudioBridge.invoke.mockResolvedValue({
      action: 'network_addresses',
      status: 'ok',
      payload: {addresses: ['192.168.1.20']},
    });
    const element = render(<DevicePanel />, {
      selectors: {
        app: {
          getDevicePanelState: () => true,
          getConnectedDevices: () => devices,
        },
      },
    });
    await act(async () => {});
    expect(element.getByDisplayValue('192.168.1.20')).toBeVisible();
  });
});
