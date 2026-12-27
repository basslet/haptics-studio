#!/usr/bin/env python3
#
# Copyright (c) Meta Platforms, Inc. and affiliates.
#
# This source code is licensed under the MIT license found in the
# LICENSE file in the root directory of this source tree.
#
"""What timeline.py and hits.py share: reading the Android app's log and the system's record.

Input: a log saved with `adb logcat -v time -s HapticTest Vibrator` (the default format is read too)
and dumps saved with `adb shell dumpsys vibrator_manager`. Android stamps both with the phone's
clock, without a year, so the two can be laid side by side.
Output: `log_lines` and `vibrations`, lists sorted by time. Not run by itself.
Example: `from vibrator_log import log_lines, vibrations`
"""

from __future__ import annotations

import argparse
import re
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path

STAMP = r"\d\d-\d\d \d\d:\d\d:\d\d\.\d{3}"


@dataclass(frozen=True)
class Vibration:
    """One entry of the system's record of the latest vibrations."""

    requested: datetime
    status: str
    started: datetime | None
    ended: datetime | None
    played: str


def when(stamp: str, like: datetime | None = None) -> datetime | None:
    """A `MM-DD HH:MM:SS.mmm` stamp, or a bare time on the day of `like`; `None` for neither."""
    if like and re.fullmatch(r"\d\d:\d\d:\d\d\.\d{3}", stamp):
        stamp = f"{like:%m-%d} {stamp}"
    if not re.fullmatch(STAMP, stamp):
        return None
    # Any leap year: the stamps carry none.
    return datetime.strptime(f"2000-{stamp}", "%Y-%m-%d %H:%M:%S.%f")


def clock(time: datetime) -> str:
    return f"{time:%H:%M:%S}.{time.microsecond // 1000:03d}"


def arguments(description: str) -> argparse.Namespace:
    """The command line of timeline.py and hits.py."""
    parser = argparse.ArgumentParser(
        description=description, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    parser.add_argument("log", type=Path, help="the saved logcat")
    parser.add_argument("dumps", type=Path, nargs="+", help="dump files, or folders of *.txt")
    parser.add_argument("--after", default="", help='leave out what is before "MM-DD HH:MM:SS.mmm"')
    parser.add_argument("--package", default="io.github.basslet.phonehapticstest")
    parser.add_argument("--tag", default="HapticTest", help="the log tag")
    return parser.parse_args()


def log_lines(path: Path, tag: str, after: str = "") -> list[tuple[datetime, str]]:
    """The app's lines: (time, text)."""
    line = re.compile(rf"({STAMP}).*?\b{re.escape(tag)}\s*(?:\(\s*\d+\))?: (.*)")
    found = []
    for match in line.finditer(path.read_text(errors="replace")):
        if match[1] >= after:
            found.append((when(match[1]), match[2]))
    return found


def vibrations(paths: list[Path], package: str, after: str = "") -> list[Vibration]:
    """The entries of `package` in all the dumps, each once, as the latest dump has it."""
    entry = re.compile(
        rf"({STAMP}) \|\s+effect \|\s+(\S+) \| duration:\s+-?\d+ms \| start: ([^|]*?) *"
        rf"\| end: ([^|]*?) *\|.*?\b{re.escape(package)}\b.*?played: (.*?)(?: \| original.*)?$",
        re.MULTILINE,
    )
    files: list[Path] = []
    for path in paths:
        files += sorted(path.glob("*.txt")) if path.is_dir() else [path]
    found = {}
    for file in files:
        for match in entry.finditer(file.read_text(errors="replace")):
            requested = when(match[1])
            if match[1] >= after:
                found[match[1]] = Vibration(
                    requested,
                    match[2],
                    when(match[3], requested),
                    when(match[4], requested),
                    match[5],
                )
    return [found[stamp] for stamp in sorted(found)]


def no_entry(what: str, args: argparse.Namespace) -> SystemExit:
    """A dump without the run would read as if the system had dropped every hit."""
    files = ", ".join(str(path) for path in args.dumps)
    return SystemExit(
        f"no entry of {args.package} for {what} in {files}: wrong or late dump, another --package,"
        " or a dump format this script does not know"
    )


def strengths(played: str) -> str:
    """What the motor was given, in a few words: kind, parts, peak and mean of 0 to 1."""
    envelope = [
        (int(ms), float(start), float(end))
        for ms, start, end in re.findall(
            r"Pwle=(\d+)ms\(amplitude=([\d.]+) @ [\d.]+Hz to ([\d.]+) @", played
        )
    ]
    # The waveform's numbers follow the phone's language, with a comma or a dot.
    steps = [
        (int(ms), float(amplitude.replace(",", ".")))
        for ms, amplitude in re.findall(r"Step=(\d+)ms\(amplitude=(\d+[.,]\d+)", played)
    ]
    if envelope:
        kind, parts = "envelope", [(ms, (start + end) / 2, end) for ms, start, end in envelope]
    elif steps:
        kind, parts = "waveform", [(ms, amplitude, amplitude) for ms, amplitude in steps]
    else:
        return played[:80]
    total = max(1, sum(ms for ms, _, _ in parts))
    mean = sum(ms * value for ms, value, _ in parts) / total
    return f"{kind} {len(parts)} parts, peak {max(p for _, _, p in parts):.2f}, mean {mean:.3f}"
