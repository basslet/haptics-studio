/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import fs from 'fs';

import MainApplication from '../src/application';
import Configs from '../src/common/configs';
import * as utils from '../src/common/utils';

/** The names of the menus the main process builds with the settings it has loaded. */
function menus(onWindows: boolean): string[] {
  jest.spyOn(utils, 'isOnWindows').mockReturnValue(onWindows);
  MainApplication.instance.reloadMenuItems();
  const menu = MainApplication.instance.getApplicationMenu();
  return menu?.items.map(item => item.label) ?? [];
}

const macMenus = ['Haptics Studio', 'File', 'Edit', 'Window', 'Help'];

// Nobody is asked to accept terms.
describe('the terms', () => {
  it.each([
    ['macOS', false, macMenus],
    ['Windows', true, ['File', 'Edit', 'Window', 'Help']],
  ])(
    'leave the whole menu to a fresh installation on %s',
    (_name, onWindows, labels) => {
      expect(menus(onWindows)).toEqual(labels);
    },
  );

  it.each([true, false])(
    'leave the whole menu and the other settings to an old installation that stored %s',
    termsAccepted => {
      const {configFilePath} = Configs.configs.app;
      fs.writeFileSync(
        configFilePath,
        JSON.stringify({recentProjects: [], userId: 'old', termsAccepted}),
      );

      Configs.instance.load();
      expect(menus(false)).toEqual(macMenus);

      Configs.instance.save();
      expect(JSON.parse(fs.readFileSync(configFilePath, 'utf8'))).toEqual({
        recentProjects: [],
        userId: 'old',
      });
    },
  );
});
