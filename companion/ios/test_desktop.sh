#!/bin/bash
# Copyright (c) Meta Platforms, Inc. and affiliates.
#
# This source code is licensed under the MIT license found in the
# LICENSE file in the root directory of this source tree.
#
# Starts the test desktop (main/README.md), once as it is and once as an older one, runs the
# app's tests against both in a simulator, and stops them.
#
# usage: companion/ios/test_desktop.sh [simulator name]
set -eu -o pipefail

cd "$(dirname "$0")"
device=${1:-iPhone 17}
port=19120
older_port=19122
logs=build/test_desktop
mkdir -p "$logs"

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

# Its own temporary folder, to find the sound it writes there.
rm -rf "$logs/tmp"
mkdir -p "$logs/tmp"
TMPDIR="$PWD/$logs/tmp" start desktop --port "$port" --code 1234
# As large as the sound of a long clip; random, as the desktop compresses its replies.
head -c 115000000 /dev/urandom >>"$(echo "$logs"/tmp/haptics-test-desktop-*/long.wav)"
start older --port "$older_port" --code 1234 --older

TEST_RUNNER_DESKTOP_PORT=$port TEST_RUNNER_OLDER_PORT=$older_port \
  xcodebuild test -project HapticsStudio.xcodeproj -scheme HapticsStudio \
  -destination "platform=iOS Simulator,name=$device" -derivedDataPath build \
  -only-testing:HapticsStudioTests/LiveDesktopTests
