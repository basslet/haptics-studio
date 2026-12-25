#!/usr/bin/env python3
# Copyright (c) Meta Platforms, Inc. and affiliates.
#
# This source code is licensed under the MIT license found in the
# LICENSE file in the root directory of this source tree.
"""Fails when a file of the pure units has too few of its lines run by the tests.

usage: check_coverage.py <result bundle of xcodebuild test>
"""

import json
import pathlib
import subprocess
import sys

FLOOR_PERCENT = 90


def main(bundle: str) -> int:
    report = json.loads(
        subprocess.check_output(["xcrun", "xccov", "view", "--report", "--json", bundle])
    )
    measured = {
        file["path"]: (file["coveredLines"], file["executableLines"])
        for target in report["targets"]
        for file in target["files"]
    }
    units = sorted((pathlib.Path(__file__).parent / "HapticsStudio" / "Units").resolve().rglob("*.swift"))
    failed = not units
    for unit in units:
        # A unit that the report does not name counts as not covered at all.
        covered, lines = measured.get(str(unit), (0, 0))
        share = 100 * covered / lines if lines else 0
        failed = failed or share < FLOOR_PERCENT
        print(f"{unit.name:20} {share:5.1f} % of {lines} lines")
    if failed:
        print(f"Each of these files needs {FLOOR_PERCENT} % of its lines covered.")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
