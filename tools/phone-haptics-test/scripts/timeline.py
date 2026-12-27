#!/usr/bin/env python3
#
# Copyright (c) Meta Platforms, Inc. and affiliates.
#
# This source code is licensed under the MIT license found in the
# LICENSE file in the root directory of this source tree.
#
"""What was asked for and what the motor played, one line each, in the order of time.

Input: the saved log and one or more dumps (see vibrator_log.py).
Output: a line starting with ">" for each log line of the app, without the single hits; an indented
line for each vibration in the system's record: status, how long it ran, and its strengths.
Example: python3 timeline.py run.log run-dump.txt --after "01-31 14:00:00.000"

A vibration that reads "cancelled_superseded" was cut off by the next one. A vibration without a
running time never started.
"""

from datetime import timedelta

from vibrator_log import arguments, clock, log_lines, no_entry, strengths, vibrations


def main() -> None:
    args = arguments(__doc__)
    out = [
        (time, f"> {text}")
        for time, text in log_lines(args.log, args.tag, args.after)
        if not text.startswith("hit ")
    ]
    if not out:
        raise SystemExit(f"no line with the tag {args.tag} in {args.log}")
    record = vibrations(args.dumps, args.package, args.after)
    # A few seconds past the last line: a loop is requested right after it.
    last = out[-1][0] + timedelta(seconds=5)
    if not any(out[0][0] <= entry.requested <= last for entry in record):
        raise no_entry("the time of the log", args)
    for entry in record:
        ran = "never started"
        if entry.started and entry.ended:
            ran = f"ran {(entry.ended - entry.started).total_seconds() * 1000:.0f} ms"
        out.append((entry.requested, f"  {entry.status}, {ran}, {strengths(entry.played)}"))
    for time, text in sorted(out, key=lambda item: item[0]):
        print(clock(time), text)


if __name__ == "__main__":
    main()
