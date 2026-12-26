/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import React from 'react';
import {IpcInvokeChannel} from '../../../../../../shared/ipc-channels';
import {typedInvoke} from '../../../../../../shared/typed-ipc';
import {AppContext} from '../../../../containers/App';
import {createAppStyle} from '../../../../styles/theme.style';

/** How soon a changed network shows */
const REFRESH_MS = 3000;

const useStyles = createAppStyle(theme => ({
  container: {
    display: 'flex',
    flexDirection: 'column',
    alignItems: 'center',
    gap: theme.spacing.xs,
    width: '100%',
    boxSizing: 'border-box',
    padding: `${theme.spacing.md} ${theme.spacing.lg}`,
    borderTop: `1px solid ${theme.colors.items.separator}`,
    textAlign: 'center',
    ...theme.typography.small,
    color: theme.colors.text.secondary,
    // A field, so that the Edit menu copies from it as from any other
    '& input': {
      width: '100%',
      border: 0,
      background: 'transparent',
      fontFamily: 'inherit',
      textAlign: 'center',
      color: theme.colors.text.primary,
      ...theme.typography.heading,
    },
  },
}));

function ComputerAddress() {
  const classes = useStyles();
  const {lang} = React.useContext(AppContext);
  const [addresses, setAddresses] = React.useState<string[]>();

  React.useEffect(() => {
    let shown = true;
    const ask = async () => {
      // A failed refresh shows nothing: an old address may be wrong by now
      const response = await typedInvoke(
        IpcInvokeChannel.NetworkAddresses,
      ).catch(() => undefined);
      if (shown) setAddresses(response?.payload?.addresses);
    };
    void ask();
    const timer = setInterval(() => void ask(), REFRESH_MS);
    return () => {
      shown = false;
      clearInterval(timer);
    };
  }, []);

  if (!addresses) return null;

  return (
    <div className={classes.container}>
      {addresses.length > 0 ? (
        <>
          <span>{lang('devices.address')}</span>
          {addresses.map(address => (
            <input
              key={address}
              aria-label={lang('devices.address')}
              readOnly
              value={address}
              onClick={event => event.currentTarget.select()}
            />
          ))}
        </>
      ) : (
        <span>{lang('devices.address-none')}</span>
      )}
    </div>
  );
}

export default React.memo(ComputerAddress);
