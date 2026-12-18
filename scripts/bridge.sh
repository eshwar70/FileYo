#!/bin/bash
# Use Android NDK r28c. The PDFium .so files and public headers are staged by scripts/engines.py.
set -eu
cd "$(dirname "$0")/.."
toolchain="${LLVM_TOOLCHAIN:-${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.2.13676358}/toolchains/llvm/prebuilt/linux-x86_64}"
for abi in x86_64 arm64-v8a; do
    case "$abi" in
        x86_64) target=x86_64-linux-android31 ;;
        arm64-v8a) target=aarch64-linux-android31 ;;
    esac
    libdir="third_party/pdf-prebuilt/jniLibs/$abi"
    "$toolchain/bin/clang++" --target="$target" --sysroot="$toolchain/sysroot" \
        -std=c++17 -fPIC -shared -O2 -fvisibility=hidden -static-libstdc++ \
        -Wl,-z,max-page-size=16384,-z,defs,-soname,liboopdf.so -s \
        -Ithird_party/pdf-prebuilt/include engine-pdf/src/main/cpp/pdf_jni.cpp \
        -L"$libdir" -lpdfium -ljnigraphics -llog -o "$libdir/liboopdf.so"
done
