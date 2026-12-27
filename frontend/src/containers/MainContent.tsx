/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import React, {useContext, useEffect} from 'react';
import {useDispatch} from 'react-redux';

import {AppContext} from './App';
import HomePage from './HomePage';
import useActiveInput from '../hooks/useActiveInput';

function MainContent() {
  const {actions} = useContext(AppContext);
  const dispatch = useDispatch();

  useEffect(() => {
    dispatch(actions.app.getTelemetryState());
  }, []);

  useActiveInput(
    () => {
      dispatch(actions.app.toggleDefaultControls({enabled: true}));
    },
    () => {
      dispatch(actions.app.toggleDefaultControls({enabled: false}));
    },
  );

  return <HomePage />;
}

export default React.memo(MainContent);
