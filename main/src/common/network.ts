/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import {uniq} from 'lodash';
import os from 'os';

/** The port a person need not type */
const USUAL_PORT = 9999;

// VPNs, containers and virtual machines, by the names the systems give them
const VIRTUAL =
  /^(utun|tun|tap|ppp|ipsec|wg|docker|br-|bridge|veth|virbr|vmnet|vboxnet|vnic|feth|zt)|vethernet|virtualbox|vmware|tailscale|wireguard|zerotier|vpn/i;

/**
 * What a person types on a phone to reach this computer: its IPv4 addresses,
 * each with the port if that is not the usual one. Virtual and link-local
 * addresses are left out unless there is no other; loopback never counts.
 */
export function phoneAddresses(
  interfaces: NodeJS.Dict<os.NetworkInterfaceInfo[]>,
  port: number,
): string[] {
  const all = Object.entries(interfaces).flatMap(([name, list = []]) =>
    list
      .filter(({family, internal}) => family === 'IPv4' && !internal)
      .map(({address}) => ({
        address,
        doubtful: VIRTUAL.test(name) || address.startsWith('169.254.'),
      })),
  );
  const likely = all.filter(({doubtful}) => !doubtful);
  return uniq(
    (likely.length > 0 ? likely : all).map(({address}) =>
      port === USUAL_PORT ? address : `${address}:${port}`,
    ),
  );
}
