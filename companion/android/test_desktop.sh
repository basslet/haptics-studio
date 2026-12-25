#!/bin/bash
# Copyright (c) Meta Platforms, Inc. and affiliates.
#
# This source code is licensed under the MIT license found in the
# LICENSE file in the root directory of this source tree.
#
# Starts the test desktop (main/README.md), once as it is and once as an older one, runs the
# app's tests against both in a running emulator, and stops them.
#
# usage: companion/android/test_desktop.sh      (ANDROID_SERIAL picks one of several devices)
set -eu -o pipefail

cd "$(dirname "$0")"
port=19130
older_port=19132
mkdir -p build/test_desktop
# A folder of its own for each run, to find the sound the test desktop writes there.
logs=$(mktemp -d "$PWD/build/test_desktop/run.XXXXXX")

pids=()
stop() {
  for pid in ${pids[@]+"${pids[@]}"}; do
    kill "$pid" 2>/dev/null || true
    wait "$pid" 2>/dev/null || true
  done
}
trap stop EXIT

# start <log name> <arguments of the test desktop>
start() {
  log="$logs/$1.log"
  shift
  node ../../scripts/test_desktop.js "$@" >"$log" 2>&1 &
  pids+=($!)
  for _ in $(seq 1 100); do
    grep -q '^ready:' "$log" && return
    kill -0 "$!" 2>/dev/null || break
    sleep 0.2
  done
  echo "The test desktop did not start:" >&2
  cat "$log" >&2
  exit 1
}

TMPDIR="$logs" start desktop --port "$port" --code 1234
# As large as the sound of a long clip, and random: the desktop compresses some replies.
head -c 115000000 /dev/urandom >>"$(echo "$logs"/haptics-test-desktop-*/long.wav)"
start older --port "$older_port" --code 1234 --older

runner=-Pandroid.testInstrumentationRunnerArguments
./gradlew connectedDebugAndroidTest \
  "$runner.class=io.github.basslet.hapticsstudio.desktop.LiveDesktopTest" \
  "$runner.desktopPort=$port" "$runner.olderPort=$older_port"
