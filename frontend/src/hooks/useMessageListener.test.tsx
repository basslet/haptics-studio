/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import React from 'react';
import {useStore} from 'react-redux';
import {ToolkitStore} from '@reduxjs/toolkit/dist/configureStore';

import {render, cleanup, act} from '../test-utils';
import {mockHapticsStudioBridge} from '../__mocks__/hapticsStudioBridge';
import baseClipState from '../__mocks__/clipMock';
import actions from '../state/actions';
import {initialValues, RootState} from '../state/store';
import useMessageListener from './useMessageListener';

afterEach(cleanup);

describe('useMessageListener, a clip picked on a phone', () => {
  let store: ToolkitStore;

  const TestComponent = () => {
    store = useStore() as ToolkitStore;
    useMessageListener();
    return null;
  };

  const current = () => (store.getState() as RootState).project.currentClipId;

  // What the editor does whenever the current clip changes
  const report = () =>
    act(() => {
      store.dispatch(actions.project.switchClip({clipId: current()!}));
    });

  const pickOnPhone = (clipId: string) =>
    act(() => {
      const [, listener] = mockHapticsStudioBridge.on.mock.calls.find(
        ([channel]) => channel === 'set_current_clip',
      )!;
      listener({clipId});
    });

  const pickOnDesktop = (id: string) =>
    act(() => {
      store.dispatch(actions.project.setCurrentClip({id}));
    });

  const reported = () =>
    mockHapticsStudioBridge.invoke.mock.calls
      .filter(([channel]) => channel === 'set_current_clip')
      .map(([, payload]) => (payload as {clipId: string}).clipId);

  beforeEach(() => {
    render(<TestComponent />, {
      actions,
      initialState: {
        ...initialValues,
        project: {
          ...initialValues.project,
          clips: {a: baseClipState({}), b: baseClipState({})},
          currentClipId: 'a',
        },
      },
    });
  });

  it('is not reported back, but the next choice on the desktop is', () => {
    pickOnPhone('b');
    expect(current()).toBe('b');
    report();
    expect(reported()).toEqual([]);
    pickOnDesktop('a');
    report();
    pickOnDesktop('b');
    report();
    expect(reported()).toEqual(['a', 'b']);
  });

  it('is forgotten when another clip is reported', () => {
    pickOnPhone('b');
    pickOnDesktop('a');
    report();
    pickOnDesktop('b');
    report();
    expect(reported()).toEqual(['a', 'b']);
  });

  it('does not hide a later choice when the desktop already showed it', () => {
    pickOnPhone('a');
    pickOnDesktop('b');
    report();
    pickOnDesktop('a');
    report();
    expect(reported()).toEqual(['b', 'a']);
  });
});
