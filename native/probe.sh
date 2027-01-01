#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
cache=$(cd ../../_tools-cache && pwd)
export RUSTUP_HOME="$cache/sdks/rustup" CARGO_HOME="$cache/caches/cargo"
export PATH="$CARGO_HOME/bin:$PATH"
ndk=${ANDROID_NDK_HOME:-${ANDROID_HOME:?}/ndk/28.2.13676358}
for arch in x86_64 aarch64; do
    abi=$arch
    if [[ $arch == aarch64 ]]; then abi=arm64-v8a; fi
    out="app/build/engineProbe/$abi"
    mkdir -p "$out"
    rustc --edition 2021 --crate-type cdylib -Dwarnings -O --target "$arch-linux-android" \
        -C panic=abort -C strip=debuginfo -C link-arg=-Wl,-z,max-page-size=16384 \
        -C linker="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/$arch-linux-android35-clang" \
        native/engine_probe.rs -o "$out/libengine_probe.so"
done
./gradlew --offline -I "$cache/caches/elsewhere-offline.init.gradle" --max-workers=3 -q -PengineProbe=true :app:assembleDebug :app:assembleDebugAndroidTest
