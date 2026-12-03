/* UTF-16 安全扫描：搜索内存中 UTF-16LE 字符串（字符串对象），窗口含名字前后各 radius 字节。
 * 被 dstheta.c 包含（在 ds_safe_scan.c 之后）。 */

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeSafeScan16(JNIEnv *env, jclass clazz,
                                              jstring name, jstring outPath,
                                              jint radius, jint maxHits) {
    const char *nm = (*env)->GetStringUTFChars(env, name, 0);
    const char *op = (*env)->GetStringUTFChars(env, outPath, 0);
    if (nm == 0 || op == 0) {
        return -3;
    }
    int nameLen = (int) strlen(nm);
    if (nameLen > 120) {
        nameLen = 120;
    }
    unsigned char pat[256];
    for (int i = 0; i < nameLen; i++) {
        pat[2 * i] = (unsigned char) nm[i];
        pat[2 * i + 1] = 0;
    }
    int patLen = nameLen * 2;
    FILE *maps = fopen("/proc/self/maps", "r");
    FILE *out = fopen(op, "wb");
    if (maps == 0 || out == 0) {
        if (maps) fclose(maps);
        if (out) fclose(out);
        (*env)->ReleaseStringUTFChars(env, name, nm);
        (*env)->ReleaseStringUTFChars(env, outPath, op);
        return -1;
    }
    unsigned char *chunk = (unsigned char *) malloc(65536);
    unsigned char *rec = (unsigned char *) malloc(16384);
    int hits = 0;
    char line[512];
    while (fgets(line, sizeof(line), maps) != 0 && hits < maxHits) {
        unsigned long long s = 0, e = 0;
        char perms[8];
        if (sscanf(line, "%llx-%llx %7s", &s, &e, perms) != 3) {
            continue;
        }
        if (perms[0] != 'r' || e <= s || e - s > (512ull * 1024 * 1024)) {
            continue;
        }
        for (uintptr_t p = (uintptr_t) s; p + 32 < (uintptr_t) e && hits < maxHits;
             p += 65536) {
            size_t len = (size_t) ((uintptr_t) e - p);
            if (len > 65536) {
                len = 65536;
            }
            if (!vmRead(p, chunk, len)) {
                continue;
            }
            for (size_t off = 0; off + (size_t) patLen < len; off += 2) {
                if (memcmp(chunk + off, pat, (size_t) patLen) != 0) {
                    continue;
                }
                uintptr_t hitAddr = p + off;
                uintptr_t start = hitAddr > (uintptr_t) radius
                                  ? hitAddr - (uintptr_t) radius : 0;
                if (start < (uintptr_t) s) {
                    start = (uintptr_t) s;
                }
                size_t rl = (size_t) (radius * 2);
                if (start + rl > (uintptr_t) e) {
                    rl = (size_t) ((uintptr_t) e - start);
                }
                if (rl > 16384) {
                    rl = 16384;
                }
                if (rl == 0 || !vmRead(start, rec, rl)) {
                    continue;
                }
                int hdr[3];
                hdr[0] = (int) (hitAddr - start);
                hdr[1] = (int) rl;
                hdr[2] = 1;
                fwrite(hdr, sizeof(hdr), 1, out);
                fwrite(rec, 1, rl, out);
                hits++;
                if (hits >= maxHits) {
                    break;
                }
            }
        }
    }
    free(chunk);
    free(rec);
    fclose(out);
    fclose(maps);
    (*env)->ReleaseStringUTFChars(env, name, nm);
    (*env)->ReleaseStringUTFChars(env, outPath, op);
    LOGW("safeScan16 name=%s hits=%d", nm, hits);
    return hits;
}
