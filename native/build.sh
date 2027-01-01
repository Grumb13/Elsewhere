#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
if [[ -d ../../_tools-cache/sdks/rustup ]]; then
    export RUSTUP_HOME="${RUSTUP_HOME:-$PWD/../../_tools-cache/sdks/rustup}"
    export CARGO_HOME="${CARGO_HOME:-$PWD/../../_tools-cache/caches/cargo}"
fi
export PATH="${CARGO_HOME:-$HOME/.cargo}/bin:$PATH"
ndk=${ANDROID_NDK_HOME:-${ANDROID_HOME:?}/ndk/28.2.13676358}
for arch in x86_64 aarch64; do
    abi=$arch
    if [[ $arch == aarch64 ]]; then abi=arm64-v8a; fi
    out="app/build/rustJni/$abi"
    mkdir -p "$out"
    obj="app/build/arrays-$arch.o"
    "$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/$arch-linux-android29-clang" \
        -fPIC -Wall -Werror -O2 -c native/arrays.c -o "$obj"
    rustc --edition 2021 --crate-type cdylib --crate-name elsewhere_reader -Dwarnings -O \
        --target "$arch-linux-android" -C panic=abort -C strip=debuginfo \
        -C linker="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/$arch-linux-android29-clang" \
        -C link-arg=-Wl,-z,max-page-size=16384 -C link-arg=-Wl,-soname,libelsewhere_reader.so \
        -C link-arg="$obj" native/reader.rs -o "$out/libelsewhere_reader.so"
done
