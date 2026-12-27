/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import {app, BrowserWindow, dialog, net, shell} from 'electron';

import MainApplication from '../src/application';
import {checkForUpdates, newerRelease, Release} from '../src/updater';

const release = (tag: string, prerelease = tag.includes('-')): Release => ({
  tag_name: tag,
  prerelease,
});

const item = () =>
  MainApplication.instance.getApplicationMenu()?.getMenuItemById('updater');

const answer = (releases: unknown, ok = true) =>
  (net.fetch as jest.Mock).mockResolvedValue({
    ok,
    status: ok ? 200 : 403,
    json: () => Promise.resolve(releases),
  });

const messages = () =>
  (dialog.showMessageBox as jest.Mock).mock.calls.map(
    call => (call[call.length - 1] as {message: string}).message,
  );

describe('newerRelease', () => {
  const all = ['v2.5.0-beta.2', 'v2.4.0', 'v2.10.0-beta.1', 'v2.5.0'].map(tag =>
    release(tag),
  );

  it.each([
    [
      'a pre-release is offered the newest of all',
      '2.5.0-beta.1',
      'v2.10.0-beta.1',
    ],
    ['a full release is offered full releases only', '2.4.0', 'v2.5.0'],
    ['the newest full release has nothing newer', '2.5.0', undefined],
    ['the newest of all has nothing newer', '2.10.0-beta.1', undefined],
  ])('%s', (_name, version, tag) => {
    expect(newerRelease(all, version)?.tag_name).toBe(tag);
  });

  it('counts a full release as newer than its pre-releases', () => {
    const releases = [release('v2.5.0-beta.10'), release('v2.5.0')];
    expect(newerRelease(releases, '2.5.0-beta.9')?.tag_name).toBe('v2.5.0');
  });

  it('hides a pre-release from a full release by its mark or its version', () => {
    const releases = [release('v3.0.0', true), release('v3.0.0-rc.1', false)];
    expect(newerRelease(releases, '2.5.0')).toBeUndefined();
  });

  it('skips a tag that is no version', () => {
    expect(newerRelease([release('nightly')], '2.5.0-beta.1')).toBeUndefined();
  });
});

describe('Check for Updates', () => {
  beforeEach(() => {
    (app.getVersion as jest.Mock).mockReturnValue('2.5.0-beta.1');
    (dialog.showMessageBox as jest.Mock).mockResolvedValue({response: 0});
    MainApplication.instance.reloadMenuItems();
  });

  it('names the newer version and opens its page', async () => {
    answer([release('v2.5.0')]);
    const checking = checkForUpdates();
    expect(item()).toMatchObject({
      label: 'Checking for Updates...',
      enabled: false,
    });
    await checking;

    expect(messages()).toEqual(['Haptics Studio 2.5.0 is available.']);
    expect(shell.openExternal).toHaveBeenCalledWith(
      'https://github.com/basslet/haptics-studio/releases/tag/v2.5.0',
    );
  });

  it('opens nothing when the answer is Later or Esc', async () => {
    answer([release('v2.5.0')]);
    (dialog.showMessageBox as jest.Mock).mockResolvedValue({response: 1});
    await checkForUpdates();
    expect(dialog.showMessageBox).toHaveBeenCalledWith(
      expect.objectContaining({
        buttons: ['Open Release Page', 'Later'],
        cancelId: 1,
      }),
    );
    expect(shell.openExternal).not.toHaveBeenCalled();
  });

  it.each([
    ['on the window', false, 2],
    ['on its own when the window is gone', true, 1],
  ])('shows the message %s', async (_name, destroyed, args) => {
    const window = {isDestroyed: () => destroyed} as BrowserWindow;
    jest
      .spyOn(MainApplication.instance, 'getMainWindow')
      .mockReturnValue(window);
    answer([]);
    await checkForUpdates();
    const [call] = (dialog.showMessageBox as jest.Mock).mock.calls;
    expect(call).toHaveLength(args);
    expect(call[0] === window).toBe(!destroyed);
  });

  it('says that this is the latest version', async () => {
    answer([release('v2.5.0-beta.1')]);
    await checkForUpdates();
    expect(messages()).toEqual(['You have the latest version.']);
    expect(net.fetch).toHaveBeenCalledWith(
      expect.stringContaining('api.github.com'),
      {
        headers: {'User-Agent': 'haptics-studio'},
        credentials: 'omit',
        cache: 'no-store',
        signal: expect.any(AbortSignal),
      },
    );
    expect(shell.openExternal).not.toHaveBeenCalled();
  });

  it.each([
    [
      'there is no network',
      () =>
        (net.fetch as jest.Mock).mockRejectedValue(
          new Error('net::ERR_INTERNET_DISCONNECTED'),
        ),
    ],
    ['GitHub refuses', () => answer({message: 'rate limit'}, false)],
    ['the answer is no list', () => answer({})],
  ])(
    'says that it could not check when %s, and works again',
    async (_name, fail) => {
      fail();
      await checkForUpdates();
      expect(messages()).toEqual(['Could not check for updates.']);
      expect(item()).toMatchObject({
        label: 'Check for Updates...',
        enabled: true,
      });
    },
  );
});
