#!/usr/bin/env python3
#
# Copyright (c) Meta Platforms, Inc. and affiliates.
#
# This source code is licensed under the MIT license found in the
# LICENSE file in the root directory of this source tree.
#
"""The time between the hits in a recording.

Input: 16-bit WAV files, as the iPhone app records them. Only the first channel is read.
Output: per file the number of hits, the time between each and the next in ms, the weakest hit and
the loudest sample, both of full scale 1. A hit starts where the level of 1 ms passes a share of
the file's peak, and no second one starts within the dead time.
Example: python3 onsets.py rec/*.wav

A good run of "20 hits every 100 ms": 20 hits, gaps of 99 to 101. Uneven gaps mean the hits land on
the edges of the blocks of sound; fewer hits mean some were never played (or the file was copied
before its end). Record the "Click" clip: it has one onset for each hit. The threshold is a share of
the file's own peak, so read the peak too: the app's click peaks near 0.75, and hits far below that
were not played at full strength.
"""

from __future__ import annotations

import argparse
import array
import sys
import wave
from pathlib import Path


def levels(path: Path) -> list[float]:
    """The loudest sample of each ms, of full scale 1."""
    with wave.open(str(path)) as file:
        if file.getsampwidth() != 2:
            raise SystemExit(f"{path}: not 16-bit")
        channels, rate = file.getnchannels(), file.getframerate()
        samples = array.array("h", file.readframes(file.getnframes()))
    if sys.byteorder == "big":
        samples.byteswap()
    mono = samples[::channels]
    per_ms = rate // 1000
    return [
        max(map(abs, mono[i : i + per_ms])) / 32768 for i in range(0, len(mono) - per_ms, per_ms)
    ]


def onsets(level: list[float], threshold: float, dead_ms: int) -> list[int]:
    """The ms at which a hit starts."""
    peak = max(level, default=0)
    found: list[int] = []
    for i, value in enumerate(level):
        if value > threshold * peak and (not found or i - found[-1] >= dead_ms):
            found.append(i)
    return found


def main() -> None:
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    parser.add_argument("files", type=Path, nargs="+", help="WAV files")
    parser.add_argument("--threshold", type=float, default=0.35, help="share of the peak")
    parser.add_argument("--dead-ms", type=int, default=20, help="no second hit within this")
    args = parser.parse_args()
    for path in args.files:
        level = levels(path)
        found = onsets(level, args.threshold, args.dead_ms)
        gaps = [b - a for a, b in zip(found, found[1:])]
        weakest = min((max(level[at : at + 20]) for at in found), default=0)
        print(
            f"{path.name}: {len(found)} hits, gaps {gaps}, "
            f"weakest {weakest:.2f}, peak {max(level, default=0):.2f}"
        )


if __name__ == "__main__":
    main()
