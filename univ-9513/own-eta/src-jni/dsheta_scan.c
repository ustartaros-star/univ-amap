/* 进程内存扫描：在进程内查找 UTF-16/UTF-8 字符串并 dump 周边结构。
 * 被 dstheta.c 包含。 */

static int readLine(FILE *f, char *buf, int cap) {
    int n = 0;
    int c;
    while (n < cap - 1 && (c = fgetc(f)) != EOF && c != '\n') {
        buf[n++] = (char) c;
    }
    buf[n] = 0;
    return n;
}

typedef struct ScanCtx {
    const char *name;
    int nameLen;
    FILE *out;
    int hits;
    int maxHits;
    int radius;
    int written;
    uintptr_t lastPage;
} ScanCtx;

static void dumpAround(ScanCtx *ctx, uintptr_t addr, uintptr_t regionStart,
                       uintptr_t regionEnd, const char *regionName) {
    uintptr_t page = addr & ~(uintptr_t) 0xfff;
    if (page == ctx->lastPage) {
        return;
    }
    ctx->lastPage = page;
    uintptr_t a = addr - ctx->radius;
    if (a < regionStart) a = regionStart;
    uintptr_t b = addr + ctx->radius;
    if (b > regionEnd) b = regionEnd;
    if (b <= a) return;
    unsigned char *p = (unsigned char *) a;
    int len = (int) (b - a);
    char header[64];
    int hn = snprintf(header, sizeof(header), "HIT %p off %ld reg %s\n",
                      (void *) addr, (long) (addr - a), regionName);
    fwrite(header, 1, (size_t) hn, ctx->out);
    fwrite(&a, 1, sizeof(a), ctx->out);
    fwrite(&len, 1, sizeof(len), ctx->out);
    fwrite(p, 1, (size_t) len, ctx->out);
    ctx->written += len;
    ctx->hits++;
}

static void scanUtf16(ScanCtx *ctx, uintptr_t start, uintptr_t end,
                      const char *regionName) {
    const unsigned char *n = (const unsigned char *) ctx->name;
    for (uintptr_t p = start; p + (uintptr_t) (2 * ctx->nameLen) < end; p += 2) {
        const unsigned char *q = (const unsigned char *) p;
        int ok = 1;
        for (int i = 0; i < ctx->nameLen; i++) {
            if (q[2 * i] != n[i] || q[2 * i + 1] != 0) {
                ok = 0;
                break;
            }
        }
        if (ok) {
            dumpAround(ctx, p, start, end, regionName);
            if (ctx->hits >= ctx->maxHits) return;
        }
    }
}

static void scanUtf8(ScanCtx *ctx, uintptr_t start, uintptr_t end,
                     const char *regionName) {
    for (uintptr_t p = start; p + (uintptr_t) ctx->nameLen < end; p++) {
        if (memcmp((const void *) p, ctx->name, (size_t) ctx->nameLen) == 0) {
            dumpAround(ctx, p, start, end, regionName);
            if (ctx->hits >= ctx->maxHits) return;
        }
    }
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeScanProcessMemory(JNIEnv *env, jclass clazz,
                                                     jstring name, jstring outPath,
                                                     jint radius, jint maxHits) {
    const char *nm = (*env)->GetStringUTFChars(env, name, 0);
    const char *op = (*env)->GetStringUTFChars(env, outPath, 0);
    if (nm == 0 || op == 0) {
        if (nm) (*env)->ReleaseStringUTFChars(env, name, nm);
        if (op) (*env)->ReleaseStringUTFChars(env, outPath, op);
        return -3;
    }
    FILE *maps = fopen("/proc/self/maps", "r");
    if (maps == 0) {
        (*env)->ReleaseStringUTFChars(env, name, nm);
        (*env)->ReleaseStringUTFChars(env, outPath, op);
        return -1;
    }
    FILE *out = fopen(op, "wb");
    if (out == 0) {
        fclose(maps);
        (*env)->ReleaseStringUTFChars(env, name, nm);
        (*env)->ReleaseStringUTFChars(env, outPath, op);
        return -2;
    }
    ScanCtx ctx;
    memset(&ctx, 0, sizeof(ctx));
    ctx.name = nm;
    ctx.nameLen = (int) strlen(nm);
    ctx.out = out;
    ctx.maxHits = maxHits > 0 ? maxHits : 30;
    ctx.radius = radius > 0 ? radius : 512;
    ctx.lastPage = 0;
    char line[512];
    int scanned = 0;
    while (readLine(maps, line, sizeof(line)) > 0 && ctx.hits < ctx.maxHits) {
        unsigned long long s = 0, e = 0;
        char perms[8];
        char region[400];
        region[0] = 0;
        int n = sscanf(line, "%llx-%llx %7s %*s %*s %*s %399s", &s, &e, perms, region);
        if (n < 3) continue;
        if (perms[0] != 'r' || perms[1] != 'w') continue;
        if (e <= s || e - s > (768ull * 1024 * 1024)) continue;
        scanned++;
        scanUtf16(&ctx, (uintptr_t) s, (uintptr_t) e, region);
        if (ctx.hits < ctx.maxHits) {
            scanUtf8(&ctx, (uintptr_t) s, (uintptr_t) e, region);
        }
    }
    int total = ctx.hits;
    fclose(out);
    fclose(maps);
    (*env)->ReleaseStringUTFChars(env, name, nm);
    (*env)->ReleaseStringUTFChars(env, outPath, op);
    LOGW("scan done hits=%d scannedRegions=%d written=%d", total, scanned, ctx.written);
    return total;
}
