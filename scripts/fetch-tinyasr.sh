#!/usr/bin/env bash
# Builds TinyASR (Telegram's small speech recognizer, Apache-2.0) for Android into app/src/main/cpp/tinyasr/<abi>/,
# where CMake links it. It is built from source at one pinned commit, not committed here. Without it the app still
# builds, and recordings are written down by the phone's own recognizer as before. Needs git and Rust (rustup).
set -euo pipefail
cd "$(dirname "$0")/.."
REV=388ffb2eb7d3ba39d9c6b39272f2d6a47b1dc454
out="app/src/main/cpp/tinyasr/arm64-v8a"
if [ -s "$out/libtinyasr.a" ] && [ "$(cat "$out/rev" 2>/dev/null)" = "$REV" ]; then echo "tinyasr already built"; exit 0; fi
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
git -C "$tmp" init -q src
# Only the code: the models in that repository are large, and the app downloads the one it needs.
git -C "$tmp/src" remote add origin https://github.com/dkaraush/tinyasr
git -C "$tmp/src" sparse-checkout set --no-cone '/*' '!/models/' '!/web/'
git -C "$tmp/src" fetch -q --depth 1 --filter=blob:none origin "$REV"
git -C "$tmp/src" checkout -q FETCH_HEAD
[ "$(git -C "$tmp/src" rev-parse HEAD)" = "$REV" ] || { echo "Not the pinned commit"; exit 1; }
rustup target add aarch64-linux-android
CARGO_TARGET_DIR="$tmp/target" cargo build --manifest-path "$tmp/src/Cargo.toml" --release --features c-api --target aarch64-linux-android
mkdir -p "$out"
cp "$tmp/target/aarch64-linux-android/release/libtinyasr.a" "$tmp/src/include/tinyasr.h" "$out/"
echo "$REV" > "$out/rev"
echo "tinyasr for arm64-v8a: $(du -h "$out/libtinyasr.a" | cut -f1)"
