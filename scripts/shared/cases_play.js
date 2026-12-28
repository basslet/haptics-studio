/**
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

// PlayLogic, written by hand from "Play modes" in docs/design/mobile-app.md.
// Events are [name, atMs], a third number is the finger (1 if absent);
// a turn is ["turn", atMs, degrees, finger].

const press = (at, ...f) => ['press', at, ...f];
const release = (at, ...f) => ['release', at, ...f];
const cancel = (at, ...f) => ['cancel', at, ...f];
const turn = (at, deg, ...f) => ['turn', at, deg, ...f];
const activate = (at) => ['activate', at];
const leave = (at) => ['leave', at];
const ended = (at) => ['ended', at];
const start = (at) => ['start', at];
const stop = (at) => ['stop', at];

const make = (mode) => (name, lengthMs, events, commands) => ({case: name, mode, lengthMs, events, commands});
const oneshot = make('oneshot');
const hold = make('hold');
const loop = make('loop');
const scroll = make('scroll');

const oneShotCases = [
  oneshot('plays on after the release', 785, [press(0), release(80), ended(785)], [start(0)]),
  oneshot('a clip under 1 s starts again at once on every press', 999,
    [press(0), release(50), press(100), release(150), press(200), release(900)],
    [start(0), start(100), start(200)]),
  oneshot('from 1 s on, a finger on the playing button stops it at once', 1000,
    [press(0), release(50), press(500)], [start(0), stop(500)]),
  oneshot('letting go after 399 ms starts it again', 1000,
    [press(0), release(50), press(500), release(899)], [start(0), stop(500), start(899)]),
  oneshot('letting go after 400 ms leaves it stopped', 1000,
    [press(0), release(50), press(500), release(900)], [start(0), stop(500)]),
  oneshot('a hold stops a long one-shot', 30000,
    [press(0), release(80), press(5000), release(5500)], [start(0), stop(5000)]),
  oneshot('the press that started a clip never stops it', 30000, [press(0), release(20000)], [start(0)]),
  oneshot('after a hold, the next press starts it', 30000,
    [press(0), release(80), press(5000), release(5500), press(6000), release(6010)],
    [start(0), stop(5000), start(6000)]),
  oneshot('a cancel within 400 ms counts as a tap', 30000,
    [press(0), release(80), press(500), cancel(600)], [start(0), stop(500), start(600)]),
  oneshot('a cancel after 400 ms counts as the end of a hold', 30000,
    [press(0), release(80), press(500), cancel(900)], [start(0), stop(500)]),
  oneshot('a cancel of the starting press changes nothing', 30000, [press(0), cancel(80)], [start(0)]),
  oneshot('after the end a press starts, without a stop', 30000,
    [press(0), release(80), ended(30000), press(31000)], [start(0), start(31000)]),
  oneshot('the end while the starting finger is down', 1000,
    [press(0), ended(1200), release(1500)], [start(0)]),
  oneshot('a late end of a stopped play changes nothing', 30000,
    [press(0), release(80), press(500), ended(600), release(700)], [start(0), stop(500), start(700)]),
  oneshot('a sound longer than its haptics: a finger stops both until it has ended', 1000,
    [press(0), release(80), press(1800), release(2300)], [start(0), stop(1800)]),
  oneshot('a sound longer than a short clip: a press starts again', 800,
    [press(0), release(80), press(1800), release(1850)], [start(0), start(1800)]),
  oneshot('activate starts a short clip and activate stops it', 50,
    [activate(0), activate(20)], [start(0), stop(20)]),
  oneshot('activate stops a long clip', 30000, [activate(0), activate(5000)], [start(0), stop(5000)]),
  oneshot('activate after the end starts again', 785,
    [activate(0), ended(785), activate(900)], [start(0), start(900)]),
  oneshot('a finger stops what activate started', 30000,
    [activate(0), press(500), release(2000)], [start(0), stop(500)]),
  oneshot('activate while a finger is down does nothing', 30000,
    [press(0), activate(100), release(200)], [start(0)]),
  oneshot('leaving stops the clip', 30000, [press(0), release(80), leave(500)], [start(0), stop(500)]),
  oneshot('leaving after the end does nothing', 785, [press(0), release(80), ended(785), leave(900)], [start(0)]),
  oneshot('leaving during the stopping press does not restart it', 30000,
    [press(0), release(80), press(500), leave(600), release(700)], [start(0), stop(500)]),
  oneshot('after leaving, a press starts', 30000,
    [press(0), leave(100), release(150), press(200)], [start(0), stop(100), start(200)]),
  oneshot('a second finger does not stop or restart', 30000,
    [press(0), press(100, 2), release(200, 2), release(300)], [start(0)]),
  oneshot('a second finger does not restart a short clip', 50,
    [press(0), press(100, 2), release(200, 2)], [start(0)]),
  oneshot('a second finger during the stopping press does nothing', 30000,
    [press(0), release(80), press(500), press(600, 2), release(650, 2), release(700)],
    [start(0), stop(500), start(700)]),
  oneshot('an empty clip plays nothing', 0, [press(0), release(500), activate(600), leave(700)], []),
];

const holdAndLoopCases = [
  hold('plays while pressed', 30000, [press(0), release(500)], [start(0), stop(500)]),
  hold('plays once: nothing to stop after the end', 1000, [press(0), ended(1000), release(1500)], [start(0)]),
  hold('pressing again after the end plays again', 1000,
    [press(0), ended(1000), release(1500), press(2000), release(2100)], [start(0), start(2000), stop(2100)]),
  hold('a release before the sound has ended stops it', 1000, [press(0), release(1800)], [start(0), stop(1800)]),
  hold('a short clip is stopped by the release', 50, [press(0), release(20)], [start(0), stop(20)]),
  hold('a cancel counts as a release', 1000, [press(0), cancel(300)], [start(0), stop(300)]),
  hold('activate starts and activate stops', 1000, [activate(0), activate(400)], [start(0), stop(400)]),
  hold('leaving stops the clip', 1000,
    [press(0), leave(100), release(200)], [start(0), stop(100)]),
  hold('a second finger does not keep it running', 30000,
    [press(0), press(100, 2), release(200), release(300, 2)], [start(0), stop(200)]),
  hold('a second finger does not stop it', 30000,
    [press(0), press(100, 2), release(150, 2), release(400)], [start(0), stop(400)]),
  hold('a second finger that stays cannot start it', 30000,
    [press(0), press(100, 2), release(200), cancel(300, 2), press(400, 2), release(500, 2)],
    [start(0), stop(200), start(400), stop(500)]),
  hold('an empty clip plays nothing', 0, [press(0), release(500), activate(600)], []),
  loop('repeats while pressed, with one start', 50, [press(0), release(5000)], [start(0), stop(5000)]),
  loop('a cancel counts as a release', 785, [press(0), cancel(2000)], [start(0), stop(2000)]),
  loop('activate starts and activate stops', 785, [activate(0), activate(4000)], [start(0), stop(4000)]),
  loop('leaving stops the clip', 785, [press(0), leave(100), release(200)], [start(0), stop(100)]),
  loop('leaving stops what activate started', 785, [activate(0), leave(100)], [start(0), stop(100)]),
  loop('a second finger does not keep it running', 785,
    [press(0), press(100, 2), release(200), release(300, 2)], [start(0), stop(200)]),
  loop('an empty clip plays nothing', 0, [press(0), release(500), activate(600)], []),
];

// Steps sit every 30 degrees; a case starts with the grip on one unless it gives gripDeg.
const scrollCases = [
  scroll('a finger alone plays nothing', 460, [press(0), release(100)], []),
  scroll('a hit on reaching a step, not before', 460,
    [press(0), turn(10, 29), turn(20, 1), release(100)], [start(20), stop(100)]),
  scroll('each hit cuts off the one before', 460,
    [press(0), turn(100, 30), turn(200, 30)], [start(100), start(200)]),
  scroll('twelve steps a turn', 50,
    [press(0), ...Array.from({length: 12}, (_, i) => turn(100 * (i + 1), 30))],
    Array.from({length: 12}, (_, i) => start(100 * (i + 1)))),
  scroll('backwards hits on reaching a step too', 460,
    [press(0), turn(100, -30), turn(200, -29), turn(300, -1)], [start(100), start(300)]),
  scroll('turning back to the step just left hits it', 460,
    [press(0), turn(100, -1), turn(200, 1), turn(300, 1), turn(400, -1)], [start(200), start(400)]),
  scroll('hits are never under 50 ms apart', 460,
    [press(0), turn(10, 30), turn(59, 30), turn(60, 30), turn(109, 30), turn(110, 30)],
    [start(10), start(60), start(110)]),
  scroll('a step reached too early stays due: the first turn 50 ms after the last hit plays it, once', 460,
    [press(0), turn(10, 30), turn(50, 30), turn(60, 1), turn(120, 1), release(130)],
    [start(10), start(60), stop(130)]),
  scroll('letting go drops a due step', 460,
    [press(0), turn(10, 30), turn(30, 30), release(40), press(100), turn(110, 1), release(200)],
    [start(10), stop(40)]),
  scroll('leaving drops a due step', 460,
    [press(0), turn(10, 30), turn(30, 30), leave(40), press(100), turn(110, 1), release(200)],
    [start(10), stop(40)]),
  scroll('a turn over several steps is one hit', 460,
    [press(0), turn(100, 125), turn(200, 24), turn(300, 1)], [start(100), start(300)]),
  scroll('the grip stays where it was left', 460,
    [press(0), turn(10, 20), release(20), press(500), turn(510, 10)], [start(510)]),
  scroll('a turn without a finger does nothing', 460, [turn(0, 90), press(10), release(20), turn(30, 90)], []),
  scroll('a cancel counts as letting go', 460, [press(0), turn(10, 30), cancel(20)], [start(10), stop(20)]),
  scroll('nothing to stop after the end', 460, [press(0), turn(10, 30), ended(470), release(600)], [start(10)]),
  scroll('there is no button to activate', 460, [activate(0)], []),
  scroll('leaving stops the clip and lets the grip go', 460,
    [press(0), turn(10, 30), leave(20), turn(100, 30), release(200)], [start(10), stop(20)]),
  scroll('a second finger neither turns nor stops', 460,
    [press(0), press(5, 2), turn(10, 30, 2), turn(20, 30), turn(100, 30, 2), release(110, 2), release(200)],
    [start(20), stop(200)]),
  scroll('an empty clip plays nothing', 0, [press(0), turn(100, 90), release(200)], []),
  {
    ...scroll('the steps stay where they are for a grip between two of them', 460,
      [press(0), turn(10, 14), turn(20, 1), release(100)], [start(20), stop(100)]),
    gripDeg: 105,
  },
];

module.exports = {PlayLogic: [...oneShotCases, ...holdAndLoopCases, ...scrollCases]};
