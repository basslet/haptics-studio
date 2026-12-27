/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import {dialog, MessageBoxOptions, net, shell} from 'electron';
import semver from 'semver';

import MainApplication from './application';
import Logger from './common/logger';
import {getAppVersion} from './common/utils';

// scripts/probe_releases.js asks GitHub and Electron for what this file relies on.
// shortcut: reads the first 100 releases, follow GitHub's pages before there are more.
const RELEASES =
  'https://api.github.com/repos/basslet/haptics-studio/releases?per_page=100';
const RELEASE_PAGE = 'https://github.com/basslet/haptics-studio/releases/tag/';
const TIMEOUT_MS = 10000;

/** What the app reads of a release in GitHub's list. */
export interface Release {
  tag_name: string;
  prerelease: boolean;
}

/**
 * The newest release above `version`. Only someone on a pre-release is offered pre-releases.
 * GitHub promises no order, so the versions are compared.
 */
export function newerRelease(
  releases: Release[],
  version: string,
): Release | undefined {
  const onPrerelease = semver.prerelease(version) !== null;
  return releases
    .filter(
      ({tag_name: tag, prerelease}) =>
        semver.valid(tag) &&
        semver.gt(tag, version) &&
        (onPrerelease || !(prerelease || semver.prerelease(tag))),
    )
    .sort((a, b) => semver.rcompare(a.tag_name, b.tag_name))[0];
}

async function fetchReleases(): Promise<Release[]> {
  const response = await net.fetch(RELEASES, {
    // GitHub refuses a request without a name; Electron's own would tell it the system as well.
    headers: {'User-Agent': 'haptics-studio'},
    credentials: 'omit',
    // GitHub lets its answer be kept for a minute, so a check without a network would still succeed.
    cache: 'no-store',
    signal: AbortSignal.timeout(TIMEOUT_MS),
  });
  if (!response.ok) {
    throw new Error(`GitHub answered ${response.status}`);
  }
  return (await response.json()) as Release[];
}

function updateMenuItem(label: string, enabled: boolean): void {
  const menuItem = MainApplication.instance
    .getApplicationMenu()
    ?.getMenuItemById('updater');
  if (menuItem) {
    menuItem.enabled = enabled;
    menuItem.label = label;
    MainApplication.instance.reloadMenuItems();
  }
}

/** Without a window to belong to, the message would stop the whole main process on macOS. */
async function showMessage(options: MessageBoxOptions): Promise<number> {
  const window = MainApplication.instance.getMainWindow();
  const {response} = await (window
    ? dialog.showMessageBox(window, options)
    : dialog.showMessageBox(options));
  return response;
}

/** Runs only when someone asks for it in the menu: the app contacts nobody at start. */
export async function checkForUpdates(): Promise<void> {
  const version = getAppVersion();
  let release: Release | undefined;

  updateMenuItem('Checking for Updates...', false);
  try {
    release = newerRelease(
      await fetchReleases().finally(() =>
        updateMenuItem('Check for Updates...', true),
      ),
      version,
    );
  } catch (error) {
    Logger.logError(error as Error);
    await showMessage({
      type: 'warning',
      message: 'Could not check for updates.',
      detail:
        'GitHub gave no usable answer. Check your internet connection, or try again later.',
    });
    return;
  }

  if (!release) {
    await showMessage({
      type: 'info',
      message: 'You have the latest version.',
      detail: `Haptics Studio ${version}`,
    });
    return;
  }

  const answer = await showMessage({
    type: 'info',
    message: `Haptics Studio ${semver.valid(release.tag_name)} is available.`,
    detail: `You have ${version}. The release page has the download.`,
    buttons: ['Open Release Page', 'Later'],
    defaultId: 0,
    cancelId: 1,
  });
  if (answer === 0) {
    await shell.openExternal(`${RELEASE_PAGE}${release.tag_name}`);
  }
}
