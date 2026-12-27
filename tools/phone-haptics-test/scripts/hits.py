#!/usr/bin/env python3
#
# Copyright (c) Meta Platforms, Inc. and affiliates.
#
# This source code is licensed under the MIT license found in the
# LICENSE file in the root directory of this source tree.
#
"""Per run of hits, how each asked hit fared on the motor.

Input: the saved log and the dumps taken after the runs (see vibrator_log.py). Android keeps only
the last 20 vibrations one by one, so take a dump after each run.
Output: per run one line with: hits asked for and found in the record; those that never started;
the time from the request to the motor's start and the time the motor ran (least/median/most, ms);
how long the app's call took; how many hits ended in which status; and how long the motor stayed
busy after it was told to stop, from the driver's own lines, which only an unfiltered log has.
It stops with a message where the dumps have no entry for a run.
Example: python3 hits.py run.log dumps/

A good run: every asked hit is in the record, none never started, all "finished" (or
"cancelled_by_user" where each hit cancels the one before), a start within a few ms. A start on
time does not show that the motor moved: a waveform sent while the motor is still busy starts on
time in the record and is not felt. Compare with what was felt.
"""

from __future__ import annotations

import re
import statistics
from dataclasses import dataclass, field
from datetime import datetime, timedelta

from vibrator_log import Vibration, arguments, clock, log_lines, no_entry, vibrations

HIT = re.compile(r"hit (\d+) (-?\d+) ms late, called for (\d+) ms")


@dataclass
class Run:
    started: datetime
    what: str
    # (hit, when the app asked, how long the call took)
    hits: list[tuple[int, datetime, int]] = field(default_factory=list)


def runs(lines: list[tuple[datetime, str]]) -> list[Run]:
    """A run is a line with "hits every" and the hit lines up to the next one."""
    found: list[Run] = []
    for time, text in lines:
        if "hits every" in text:
            found.append(Run(time, text))
        elif found and (hit := HIT.match(text)):
            # The line is written when the call has returned.
            asked = time - timedelta(milliseconds=int(hit[3]))
            found[-1].hits.append((int(hit[1]), asked, int(hit[3])))
        elif found and not found[-1].hits and not text.startswith(("sent:", "run over")):
            found[-1].what += f", {text}"
    return found


def spread(values: list[float]) -> str:
    if not values:
        return "-"
    return f"{min(values):.0f}/{statistics.median(values):.0f}/{max(values):.0f}"


def ms(later: datetime, earlier: datetime) -> float:
    return (later - earlier).total_seconds() * 1000


def busy(lines: list[tuple[datetime, str]]) -> list[tuple[datetime, float]]:
    """(time, ms) from each stop of a running motor until the motor says that it is off.

    Lines of the Pixels' vibrator driver, log tag "Vibrator"; other phones may write none.
    """
    found, stop = [], None
    for time, text in lines:
        if "actuator activation" in text:
            stop = time
        elif stop and "Vibrator is already off" in text:
            found.append((stop, ms(time, stop)))
            stop = None
    return found


def matches(run: Run, record: list[Vibration]) -> list[tuple[int, Vibration]]:
    found = []
    for number, asked, call in run.hits:
        # The record stamps the request while the call runs; 3 ms for the two clocks' rounding.
        match = next(
            (v for v in record if -3 <= ms(v.requested, asked) <= call + 6),
            None,
        )
        if match:
            found.append((number, match))
    return found


def report(run: Run, found: list[tuple[int, Vibration]], stops: list[float]) -> str:
    statuses: dict[str, int] = {}
    for _, entry in found:
        statuses[entry.status] = statuses.get(entry.status, 0) + 1
    never = [number for number, entry in found if not entry.started]
    wait = [ms(v.started, v.requested) for _, v in found if v.started]
    ran = [ms(v.ended, v.started) for _, v in found if v.started and v.ended]
    return (
        f"{clock(run.started)} {run.what}\n"
        f"  asked {len(run.hits)}, in record {len(found)}, never started {len(never)} {never}"
        f" | start after request ms {spread(wait)} | ran ms {spread(ran)}"
        f" | call ms {spread([call for _, _, call in run.hits])} {statuses}\n"
        f"  motor busy after a stop ms {spread(stops)} ({len(stops)} stops)"
    )


def main() -> None:
    args = arguments(__doc__)
    record = vibrations(args.dumps, args.package, args.after)
    found = runs(log_lines(args.log, args.tag, args.after))
    if not found:
        raise SystemExit(f'no run of hits in {args.log}: no line with "hits every"')
    motor = busy(log_lines(args.log, "Vibrator", args.after))
    for run in found:
        if not run.hits:
            print(f"{clock(run.started)} {run.what}\n  stopped before the first hit")
            continue
        entries = matches(run, record)
        if not entries:
            raise no_entry(f"the run of {clock(run.started)}", args)
        # Up to a second after the last hit: what comes later belongs to another button.
        first, last = run.hits[0][1], run.hits[-1][1] + timedelta(seconds=1)
        print(report(run, entries, [value for time, value in motor if first <= time <= last]))


if __name__ == "__main__":
    main()
