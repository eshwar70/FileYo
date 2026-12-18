#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
src=native/xz
common=(-std=gnu11 -O2 -DXZ_USE_CRC64 -DXZ_DEC_ARM64 -I"$src/vendor" "$src/unpack.c" "$src"/vendor/*.c)
if [[ ${1:-} == --host ]]; then
    cc "${common[@]}" -pthread -o "${2:?specify host test executable}"
    exit
fi
toolchain="${LLVM_TOOLCHAIN:-${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.2.13676358}/toolchains/llvm/prebuilt/linux-x86_64}"
out=third_party/packed/jniLibs/arm64-v8a
mkdir -p "$out"
"$toolchain/bin/clang" --target=aarch64-linux-android31 --sysroot="$toolchain/sysroot" \
    -fPIC -shared -fvisibility=hidden -Wl,-z,max-page-size=16384,-z,defs,-soname,libfileyoxz.so -s \
    "${common[@]}" -landroid -ldl -o "$out/libfileyoxz.so"
