// SPDX-License-Identifier: GPL-3.0-or-later
#include <errno.h>
#include <pthread.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdlib.h>
#include <unistd.h>
#include "xz.h"

enum { CHUNK = 64 * 1024 };
static pthread_once_t crc_once = PTHREAD_ONCE_INIT;
static void init_crc(void) {
    xz_crc32_init();
    xz_crc64_init();
}

static bool write_all(int fd, const uint8_t *data, size_t len) {
    while (len) {
        ssize_t n = write(fd, data, len);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return false;
        data += n;
        len -= n;
    }
    return true;
}

typedef int (*Reader)(void *, void *, size_t);

// Accept one complete CRC64 XZ stream, rejecting trailing data or excess output.
static bool unpack(Reader reader, void *source, int fd, int64_t remaining) {
    if (fd < 0 || remaining <= 0 || pthread_once(&crc_once, init_crc)) return false;
    uint8_t *buf = malloc(2 * CHUNK);
    if (!buf) return false;
    struct xz_dec *decoder = xz_dec_init(XZ_DYNALLOC, 64U << 20);
    bool ok = false;
    if (decoder) {
        struct xz_buf b = {.in=buf, .out=buf + CHUNK, .out_size=CHUNK};
        while (b.in_size < 12) {
            int n = reader(source, buf + b.in_size, 12 - b.in_size);
            if (n <= 0) goto done;
            b.in_size += n;
        }
        if (buf[7] != 4) goto done; // Stream Flags check ID = CRC64
        for (;;) {
            if (b.in_pos == b.in_size) {
                int n = reader(source, buf, CHUNK);
                if (n < 0) break;
                b.in_pos = 0;
                b.in_size = n;
            }
            enum xz_ret ret = xz_dec_run(decoder, &b);
            if (ret != XZ_OK && ret != XZ_STREAM_END) break;
            if (b.out_pos > (uint64_t)remaining || !write_all(fd, b.out, b.out_pos)) break;
            remaining -= b.out_pos;
            b.out_pos = 0;
            if (ret == XZ_STREAM_END) {
                ok = remaining == 0 && b.in_size == b.in_pos && reader(source, buf, 1) == 0;
                break;
            }
        }
done:
        xz_dec_end(decoder);
    }
    free(buf);
    return ok;
}

#ifdef __ANDROID__
#include <android/asset_manager_jni.h>
#include <dlfcn.h>

// Make the original SONAME available to libandroidapp without separately
// invoking JNI_OnLoad. Keep the loader reference until the Office process exits.
JNIEXPORT void JNICALL Java_dev_offlineoffice_office_PackedOffice_preload(
        JNIEnv *env, jobject self, jstring path) {
    (void)self;
    jclass exception = (*env)->FindClass(env, "java/io/IOException");
    if (!exception) return;
    if (!path) {
        (*env)->ThrowNew(env, exception, "Missing Office library path");
        return;
    }
    const char *name = (*env)->GetStringUTFChars(env, path, NULL);
    if (!name) return;
    dlerror();
    if (!dlopen(name, RTLD_NOW | RTLD_LOCAL)) {
        const char *err = dlerror();
        (*env)->ThrowNew(env, exception, err ? err : "Office library failed to load");
    }
    (*env)->ReleaseStringUTFChars(env, path, name);
}

static int read_asset(void *asset, void *data, size_t n) {
    return AAsset_read(asset, data, n);
}

JNIEXPORT jboolean JNICALL Java_dev_offlineoffice_office_PackedOffice_unpack(
        JNIEnv *env, jobject self, jobject assets, jstring name, jint fd, jlong length) {
    (void)self;
    if (!assets || !name) return JNI_FALSE;
    AAssetManager *manager = AAssetManager_fromJava(env, assets);
    if (!manager) return JNI_FALSE;
    const char *path = (*env)->GetStringUTFChars(env, name, NULL);
    if (!path) return JNI_FALSE;
    AAsset *asset = AAssetManager_open(manager, path, AASSET_MODE_STREAMING);
    (*env)->ReleaseStringUTFChars(env, name, path);
    if (!asset) return JNI_FALSE;
    bool success = unpack(read_asset, asset, fd, length);
    AAsset_close(asset);
    return success ? JNI_TRUE : JNI_FALSE;
}
#else
static int read_file(void *arg, void *data, size_t n) {
    (void)arg;
    return read(STDIN_FILENO, data, n);
}
int main(int argc, char **argv) {
    return argc == 2 && unpack(read_file, NULL, STDOUT_FILENO, atoll(argv[1])) ? 0 : 1;
}
#endif
