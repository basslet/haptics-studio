/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import {IpcInvokeChannel} from '../../../shared';
import MainApplication from '../../src/application';
import listeners from '../../src/listeners/updater';
import {ipcRenderer} from '../mocks/electron';
import {autoUpdater} from '../mocks/electron-updater';

describe('updater listeners', () => {
  it('reports a failed download and leaves Check for Updates alone', async () => {
    listeners();
    MainApplication.instance.reloadMenuItems();
    autoUpdater.downloadUpdate.mockRejectedValue(
      new Error('Please check update first'),
    );
    const sendToUI = jest
      .spyOn(MainApplication.instance, 'sendToUI')
      .mockImplementation();

    await ipcRenderer.invoke(IpcInvokeChannel.DownloadUpdate);
    await new Promise(resolve => setTimeout(resolve, 5));

    expect(sendToUI).toHaveBeenCalledWith('update_error');
    expect(
      MainApplication.instance.getApplicationMenu()?.getMenuItemById('updater'),
    ).toMatchObject({label: 'Check for Updates...', enabled: true});
  });
});
