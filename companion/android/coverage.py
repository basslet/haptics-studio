#!/usr/bin/env python3
# Copyright (c) Meta Platforms, Inc. and affiliates.
#
# This source code is licensed under the MIT license found in the
# LICENSE file in the root directory of this source tree.

"""Fails when a pure unit has less than 90 % of its lines covered by the unit tests.

Run: python3 coverage.py app/build/reports/coverage/test/debug/report.xml
"""

import sys
import xml.etree.ElementTree as ET
from typing import List

FLOOR = 90
UNITS = {
    "Shape": ["Shape.kt"],
    "Ring": ["Ring.kt"],
    "Dial": ["Dial.kt"],
    "PlayLogic": ["PlayLogic.kt"],
    "Simpler": ["Simpler.kt", "SimplerAhap.kt"],
}


def too_low(report: ET.Element) -> List[str]:
    """Prints the share of each unit and returns the units below the floor."""
    lines = {}
    for source in report.iterfind("package[@name='io/github/basslet/hapticsstudio/units']/sourcefile"):
        counter = source.find("counter[@type='LINE']")
        if counter is not None:
            lines[source.get("name")] = (int(counter.get("covered")), int(counter.get("missed")))
    failed = []
    for unit, files in UNITS.items():
        # A file the report does not know counts as not covered at all.
        covered = sum(lines.get(name, (0, 1))[0] for name in files)
        total = sum(sum(lines.get(name, (0, 1))) for name in files)
        print(f"{unit:10} {100 * covered / total:5.1f} % of {total} lines")
        if any(name not in lines for name in files) or 100 * covered < FLOOR * total:
            failed.append(unit)
    return failed


def self_check() -> None:
    def report(covered: int) -> ET.Element:
        sources = "".join(
            f'<sourcefile name="{name}"><counter type="LINE" covered="{covered}" missed="{100 - covered}"/></sourcefile>'
            for files in UNITS.values()
            for name in files
        )
        return ET.fromstring(f'<report><package name="io/github/basslet/hapticsstudio/units">{sources}</package></report>')

    assert too_low(report(FLOOR)) == []
    assert too_low(report(FLOOR - 1)) == list(UNITS)
    assert too_low(ET.fromstring("<report/>")) == list(UNITS)


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-check"]:
        self_check()
        sys.exit(0)
    below = too_low(ET.parse(sys.argv[1]).getroot())
    if below:
        sys.exit(f"Under {FLOOR} % of lines covered: {', '.join(below)}")
