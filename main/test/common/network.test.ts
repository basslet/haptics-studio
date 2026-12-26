/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import os from 'os';

import {phoneAddresses} from '../../src/common/network';

type Interfaces = NodeJS.Dict<os.NetworkInterfaceInfo[]>;

const ipv4 = (address: string, internal = false): os.NetworkInterfaceInfo => ({
  address,
  internal,
  family: 'IPv4',
  netmask: '255.255.255.0',
  mac: '00:00:00:00:00:00',
  cidr: `${address}/24`,
});

const ipv6 = (address: string): os.NetworkInterfaceInfo => ({
  address,
  internal: false,
  family: 'IPv6',
  netmask: 'ffff:ffff:ffff:ffff::',
  mac: '00:00:00:00:00:00',
  cidr: `${address}/64`,
  scopeid: 0,
});

// Addresses are made up. The Mac's names and families are as a Mac reports them;
// the Linux and Windows lists below are written down, not recorded.
const loopback = {lo0: [ipv4('127.0.0.1', true)]};
const mac: Interfaces = {
  ...loopback,
  en7: [ipv6('fe80::1'), ipv4('192.168.1.21')],
  en0: [ipv6('fe80::2'), ipv4('192.168.1.20')],
  awdl0: [ipv6('fe80::3')],
  llw0: [ipv6('fe80::4')],
  utun0: [ipv6('fe80::5')],
  utun4: [ipv6('fe80::6'), ipv4('100.101.102.103')],
};

describe('phoneAddresses', () => {
  const cases: [string, Interfaces, string[]][] = [
    [
      'Wi-Fi and Ethernet beside a VPN',
      mac,
      ['192.168.1.21', '192.168.1.20'],
    ],
    [
      'Docker and a virtual machine on Linux',
      {
        lo: [ipv4('127.0.0.1', true)],
        wlp2s0: [ipv4('192.168.1.30')],
        docker0: [ipv4('172.17.0.1')],
        'br-1a2b3c': [ipv4('172.18.0.1')],
        veth9f: [ipv4('172.19.0.1')],
        virbr0: [ipv4('192.168.122.1')],
      },
      ['192.168.1.30'],
    ],
    [
      'the virtual adapters of Windows',
      {
        'Wi-Fi': [ipv4('192.168.1.40')],
        'vEthernet (WSL (Hyper-V firewall))': [ipv4('172.20.0.1')],
        'VirtualBox Host-Only Network': [ipv4('192.168.56.1')],
        'VMware Network Adapter VMnet8': [ipv4('192.168.80.1')],
        Tailscale: [ipv4('100.101.102.103')],
        'Ethernet 2': [ipv4('169.254.10.10')],
        'Loopback Pseudo-Interface 1': [ipv4('127.0.0.1', true)],
      },
      ['192.168.1.40'],
    ],
    [
      'the adapters of Parallels and ZeroTier',
      {
        en0: [ipv4('192.168.1.50')],
        vnic0: [ipv4('10.211.55.2')],
        feth1234: [ipv4('10.147.17.1')],
        ztabcdef12: [ipv4('10.147.18.1')],
      },
      ['192.168.1.50'],
    ],
    [
      'two adapters with the same address',
      {en0: [ipv4('192.168.1.60')], en1: [ipv4('192.168.1.60')]},
      ['192.168.1.60'],
    ],
    [
      'only a VPN and a link-local address left',
      {
        ...loopback,
        en0: [ipv4('169.254.7.7')],
        utun4: [ipv4('100.101.102.103')],
      },
      ['169.254.7.7', '100.101.102.103'],
    ],
    ['no network', {...loopback, en0: [ipv6('fe80::2')]}, []],
    ['nothing at all', {}, []],
  ];

  it.each(cases)('with %s', (_, interfaces, addresses) => {
    expect(phoneAddresses(interfaces, 9999)).toEqual(addresses);
  });

  it('adds a port that is not the usual one', () => {
    expect(phoneAddresses(mac, 19999)).toEqual([
      '192.168.1.21:19999',
      '192.168.1.20:19999',
    ]);
  });
});
