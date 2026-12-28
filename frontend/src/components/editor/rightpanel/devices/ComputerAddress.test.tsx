/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import React from 'react';
import {act} from 'react-dom/test-utils';

import {render, cleanup, fireEvent} from '../../../../test-utils';
import {mockHapticsStudioBridge} from '../../../../__mocks__/hapticsStudioBridge';
import ComputerAddress from './ComputerAddress';

const answer = (addresses: string[]) =>
  mockHapticsStudioBridge.invoke.mockResolvedValue({
    action: 'network_addresses',
    status: 'ok',
    payload: {addresses},
  });

const settle = () => act(async () => {});

const values = (element: HTMLElement) =>
  Array.from(element.querySelectorAll('input')).map(input => input.value);

describe('<ComputerAddress />', () => {
  beforeEach(() => jest.useFakeTimers());

  afterEach(() => {
    cleanup();
    jest.useRealTimers();
  });

  it('shows each address as text that can be selected', async () => {
    answer(['192.168.1.20', '192.168.1.21:19999']);
    const element = render(<ComputerAddress />, {});
    await settle();
    expect(values(element.container)).toEqual([
      '192.168.1.20',
      '192.168.1.21:19999',
    ]);
    const input = element.container.querySelector('input')!;
    expect(input.readOnly).toBe(true);
    for (let click = 0; click < 2; click++) {
      input.setSelectionRange(3, 3);
      fireEvent.click(input);
      expect([input.selectionStart, input.selectionEnd]).toEqual([
        0,
        '192.168.1.20'.length,
      ]);
    }
  });

  it.each([
    [
      'an error',
      () =>
        mockHapticsStudioBridge.invoke.mockResolvedValue({
          action: 'network_addresses',
          status: 'error',
        }),
    ],
    [
      'no answer',
      () => mockHapticsStudioBridge.invoke.mockRejectedValue(new Error('no')),
    ],
  ])('shows no old address after %s', async (_, fail) => {
    answer(['192.168.1.20']);
    const element = render(<ComputerAddress />, {});
    await settle();

    fail();
    jest.advanceTimersByTime(3000);
    await settle();
    expect(element.container.textContent).toBe('');
  });

  it('follows the network while it is shown', async () => {
    answer(['192.168.1.20']);
    const element = render(<ComputerAddress />, {});
    await settle();

    answer([]);
    jest.advanceTimersByTime(3000);
    await settle();
    expect(values(element.container)).toEqual([]);
    expect(element.getByText(/check this computer's network connection/i)).toBeVisible();

    answer(['10.0.0.5']);
    jest.advanceTimersByTime(3000);
    await settle();
    expect(values(element.container)).toEqual(['10.0.0.5']);

    element.unmount();
    await settle();
    mockHapticsStudioBridge.invoke.mockClear();
    jest.advanceTimersByTime(9000);
    expect(mockHapticsStudioBridge.invoke).not.toHaveBeenCalled();
  });

  it('says nothing about the network before the first answer', () => {
    mockHapticsStudioBridge.invoke.mockReturnValue(new Promise(() => {}));
    const element = render(<ComputerAddress />, {});
    expect(element.container.textContent).toBe('');
  });
});
