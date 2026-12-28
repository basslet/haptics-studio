#!/bin/bash
# SPDX-License-Identifier: MIT
#
# Builds the Haptics SDK for the app and for its unit tests. Gradle runs it.
#   build_sdk.sh <output folder> <ABI>...   libraries for phones, with ANDROID_NDK_HOME set
#   build_sdk.sh <output folder>            the library for this computer
# CARGO_TARGET_DIR takes what Cargo builds.
set -eu -o pipefail

fail() {
  echo "error: $1" >&2
  exit 1
}

out=$1
shift
# Gradle started from Android Studio does not know the PATH of the shell.
export PATH="$HOME/.cargo/bin:/opt/homebrew/opt/rustup/bin:$PATH"
sdk="$(cd "$(dirname "$0")/../.." && pwd)/third-party/haptics-sdk"
[ -f "$sdk/Cargo.toml" ] || fail "The Haptics SDK is not here. Run: git submodule update --init"
command -v cargo >/dev/null || fail "Rust is not installed. Get it from https://rustup.rs"

rm -rf "$out"
mkdir -p "$out"
if [ $# -gt 0 ]; then
  "$sdk/interfaces/mobile/build_android.sh" "$out" "$@"
else
  # Named, because Cargo's own configuration can build for something else.
  host="$(rustc -vV | sed -n 's/^host: //p')"
  cargo rustc --release --locked --package haptics_sdk_mobile --features android --lib \
    --crate-type cdylib --target "$host" --manifest-path "$sdk/Cargo.toml"
  for library in "$CARGO_TARGET_DIR/$host"/release/libhaptics_sdk.{so,dylib}; do
    if [ -f "$library" ]; then cp "$library" "$out/"; fi
  done
fi
