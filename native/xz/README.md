# FileYo offline engine compression

The vendor directory contains the XZ Embedded decoder sources (0BSD, see vendor/COPYING) from https://github.com/tukaani-project/xz-embedded, master snapshot 52f2742ffcc8e19ad8fed94c03b8b16337b28bd0. The app compiles the LZMA2 decoder, ARM64 filter and CRC support. Only the engine bundled in the signed APK is unpacked. External files and network content are never used as code.

For a standalone decoder test on a host with a C compiler, from the project directory run

```sh
bash scripts/build-xz.sh --host /tmp/testxz
python3 native/xz/check.py /tmp/testxz third_party/packed/assets/office-engine.xz third_party/lok/jniLibs/arm64-v8a/liblo-native-code.so
```

This checks the decompressor independently of Android's asset manager. Test the signed APK on an ARM64 phone before distribution.
