#!/bin/bash
# SPDX-License-Identifier: MIT
#
# Builds the Haptics SDK for the platform the app is built for. Xcode runs it with its settings.
set -eu -o pipefail

fail() {
  echo "error: $1" >&2
  exit 1
}

case $PLATFORM_NAME in
  iphoneos) target=aarch64-apple-ios ;;
  iphonesimulator) target=aarch64-apple-ios-sim ;;
  *) fail "The Haptics SDK is not built for $PLATFORM_NAME." ;;
esac
# Xcode does not know the PATH of the shell.
export PATH="$HOME/.cargo/bin:/opt/homebrew/opt/rustup/bin:$PATH"
sdk="$SRCROOT/../../third-party/haptics-sdk"
[ -f "$sdk/Cargo.toml" ] || fail "The Haptics SDK is not here. Run: git submodule update --init"
command -v cargo >/dev/null || fail "Rust is not installed. Get it from https://rustup.rs"
[ -d "$(rustc --print sysroot)/lib/rustlib/$target" ] ||
  fail "Rust cannot build for this platform yet. Run: rustup target add $target"

# Rust writes the paths of its sources into the library, and they begin with the builder's name.
export CARGO_ENCODED_RUSTFLAGS="--remap-path-prefix=$HOME=/home"
cargo build --release --locked --package haptics_sdk_mobile --target "$target" \
  --manifest-path "$sdk/Cargo.toml" --target-dir "$OBJROOT/haptics-sdk"
