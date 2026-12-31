#!/bin/bash
# Builds the Rust library for every system and puts it where Granite Core picks it up.
# Needs: rustup target add <the targets below>; pip install ziglang cargo-zigbuild
set -e
cd "$(dirname "$0")"
export MACOSX_DEPLOYMENT_TARGET=11.0
OUT=../core/src/rust-1.19-26.2/resources/natives; mkdir -p $OUT
build() { cargo zigbuild --release --target "$1"; cp "target/${1%%.*}/release/$2" "$OUT/granite_native-$3"; }
build x86_64-unknown-linux-gnu.2.17 libgranite_native.so linux-x86_64.so
build aarch64-unknown-linux-gnu.2.17 libgranite_native.so linux-aarch64.so
build x86_64-pc-windows-gnu granite_native.dll windows-x86_64.dll
build x86_64-apple-darwin libgranite_native.dylib macos-x86_64.dylib
build aarch64-apple-darwin libgranite_native.dylib macos-aarch64.dylib
ls -l $OUT
