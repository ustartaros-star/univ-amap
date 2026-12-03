/* 安全内存扫描：用 process_vm_readv 读取，坏页返回 EFAULT 而不是 SIGSEGV。
 * 被 dstheta.c 包含（在 dstheta_scan.c 之后）。 */

#include <sys/uio.h>
#include <sys/types.h>
extern ssize_t process_vm_readv(pid_t pid, const struct iovec *local_iov,
    unsigned long liovcnt, const struct iovec *remote_iov,
    unsigned long riovcnt, unsigned long flags);

static int vmRead(uintptr_t addr, void *buf, size_t len) {
    struct iovec local;
    struct iovec remote;
    local.iov_base = buf;
    local.iov_len = len;
    remote.iov_base = (void *) addr;
    remote.iov_len = len;
    ssize_t n = process_vm_readv(getpid(), &local, 1, &remote, 1, 0);
    return n == (ssize_t) len ? 1 : 0;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeSafeScan(JNIEnv *env, jclass clazz,
                                            jstring name, jstring outPath,
                                            jint radius, jint maxHits) {
    const char *nm = (*env)->GetStringUTFChars(env, name, 0);
    const char *op = (*env)->GetStringUTFChars(env, outPath, 0);
    if (nm == 0 || op == 0) {
        return -3;
    }
    int nameLen = (int) strlen(nm);
    FILE *maps = fopen("/proc/self/maps", "r");
    FILE *out = fopen(op, "wb");
    if (maps == 0 || out == 0) {
        if (maps) fclose(maps);
        if (out) fclose(out);
        (*env)->ReleaseStringUTFChars(env, name, nm);
        (*env)->ReleaseStringUTFChars(env, outPath, op);
        return -1;
    }
    unsigned char name16[256];
    for (int i = 0; i < nameLen && i < 120; i++) {
        name16[2 * i] = (unsigned char) nm[i];
        name16[2 * i + 1] = 0;
    }
    unsigned char *chunk = (unsigned char *) malloc(65536);
    int hits = 0;
    int scanned = 0;
    uintptr_t lastPage = 0;
    char line[512];
    while (fgets(line, sizeof(line), maps) != 0 && hits < maxHits) {
        unsigned long long s = 0, e = 0;
        char perms[8];
        if (sscanf(line, "%llx-%llx %7s", &s, &e, perms) != 3) {
            continue;
        }
        if (perms[0] != 'r') {
            continue;
        }
        if (e <= s || e - s > (512ull * 1024 * 1024)) {
            continue;
        }
        scanned++;
        for (uintptr_t p = (uintptr_t) s; p + 4 < (uintptr_t) e && hits < maxHits;
             p += 65536) {
            size_t len = (size_t) ((uintptr_t) e - p);
            if (len > 65536) {
                len = 65536;
            }
            if (chunk == 0) {
                break;
            }
            if (!vmRead(p, chunk, len)) {
                continue;
            }
            for (size_t off = 0; off + (size_t) nameLen < len; off++) {
                if (memcmp(chunk + off, nm, (size_t) nameLen) == 0
                        && (p + off) / 4096 != lastPage) {
                    lastPage = (p + off) / 4096;
                    uintptr_t hitAddr = p + off;
                    unsigned char rec[16384];
                    memset(rec, 0, sizeof(rec));
                    uintptr_t start = hitAddr > (uintptr_t) radius
                                      ? hitAddr - (uintptr_t) radius : 0;
                    if (start < (uintptr_t) s) {
                        start = (uintptr_t) s;
                    }
                    size_t rl = (size_t) (radius * 2);
                    if (start + rl > (uintptr_t) e) {
                        rl = (size_t) ((uintptr_t) e - start);
                    }
                    if (rl > sizeof(rec)) {
                        rl = sizeof(rec);
                    }
                    if (vmRead(start, rec, rl)) {
                        int hdr[3];
                        hdr[0] = (int) (hitAddr - start);
                        hdr[1] = (int) rl;
                        hdr[2] = 0;
                        fwrite(hdr, sizeof(hdr), 1, out);
                        fwrite(rec, 1, rl, out);
                        hits++;
                    }
                }
            }
        }
    }
    free(chunk);
    fclose(out);
    fclose(maps);
    (*env)->ReleaseStringUTFChars(env, name, nm);
    (*env)->ReleaseStringUTFChars(env, outPath, op);
    LOGW("safeScan name=%s hits=%d scanned=%d", nm, hits, scanned);
    return hits;
}
