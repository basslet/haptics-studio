/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import {TERMS_ACCEPTED} from '../../shared';
import MainApplication from '../src/application';
import Configs from '../src/common/configs';
import * as utils from '../src/common/utils';

/** The names of the menus the main process builds with the settings of a fresh installation. */
function menusOfAFreshInstallation(onWindows: boolean): string[] {
  delete (Configs.configs as Partial<typeof Configs.configs>).termsAccepted;
  jest.spyOn(utils, 'isOnWindows').mockReturnValue(onWindows);
  MainApplication.instance.reloadMenuItems();
  const menu = MainApplication.instance.getApplicationMenu();
  return menu?.items.map(item => item.label) ?? [];
}

describe('the terms', () => {
  it.each([
    ['macOS', false, ['Haptics Studio', 'File', 'Edit', 'Window', 'Help']],
    ['Windows', true, ['File', 'Edit', 'Window', 'Help']],
  ])(
    'leave the whole menu to a fresh installation on %s',
    (_name, onWindows, labels) => {
      expect(menusOfAFreshInstallation(onWindows)).toEqual(labels);
    },
  );

  // The window's half is in frontend/src/state/app/slice.test.ts.
  it('are accepted for the menu exactly when they are for the window', () => {
    expect(menusOfAFreshInstallation(false).includes('Edit')).toBe(
      TERMS_ACCEPTED,
    );
  });
});
