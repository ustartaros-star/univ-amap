/* 内联钩子：hmi::CFillSAPAItem::convert(bl::NaviFacility&, CSAPAInfo&)
 * 偏移 0xb158a8（libautonavi.so）
 *
 * v55：dump 加大到 2KB + 2KB，并安全跟随一级指针（先解析 /proc/self/maps 可读区间），
 *      记录 append 到文件，便于还原名称/设施数组/动态状态。
 * 被 dstheta.c 包含。 */

#define CONVERT_OFFSET 0xb158a8ULL

static int installFacilityTypeHook(void);
#define DUMP_STRUCT_LEN 2048
#define FOLLOW_FIELDS 40
#define FOLLOW_LEN 192
#define FOLLOW_BASES 2

typedef struct ModRange {
    uintptr_t start;
    uintptr_t end;
} ModRange;

typedef struct ModInfo2 {
    uintptr_t base;
    int found;
    int n;
    ModRange seg[8];
} ModInfo2;

static int findLibAutonavi(struct dl_phdr_info *info, size_t size, void *data) {
    (void) size;
    ModInfo2 *mi = (ModInfo2 *) data;
    if (info->dlpi_name == 0 || strstr(info->dlpi_name, "libautonavi.so") == 0) {
        return 0;
    }
    mi->base = (uintptr_t) info->dlpi_addr;
    for (int i = 0; i < info->dlpi_phnum && mi->n < 8; i++) {
        const ElfW(Phdr) *ph = &info->dlpi_phdr[i];
        if (ph->p_type != PT_LOAD) {
            continue;
        }
        mi->seg[mi->n].start = mi->base + ph->p_vaddr;
        mi->seg[mi->n].end = mi->seg[mi->n].start + ph->p_memsz;
        mi->n++;
    }
    mi->found = 1;
    return 1;
}

static char g_convertDump[512];
static void *g_convertTramp = 0;
static volatile int g_convertCount = 0;
static volatile int g_convertInstalled = 0;

/* ---------- 可读内存区间（用于安全跟随指针） ---------- */
#define MAX_MAPS 1200
static uintptr_t g_mapStart[MAX_MAPS];
static uintptr_t g_mapEnd[MAX_MAPS];
static int g_mapCount = 0;

static void loadReadableMaps(void) {
    if (g_mapCount > 0) {
        return;
    }
    FILE *f = fopen("/proc/self/maps", "r");
    if (f == 0) {
        return;
    }
    char line[512];
    while (fgets(line, sizeof(line), f) != 0 && g_mapCount < MAX_MAPS) {
        unsigned long long s = 0, e = 0;
        char perms[8];
        if (sscanf(line, "%llx-%llx %7s", &s, &e, perms) != 3) {
            continue;
        }
        if (perms[0] != 'r') {
            continue;
        }
        g_mapStart[g_mapCount] = (uintptr_t) s;
        g_mapEnd[g_mapCount] = (uintptr_t) e;
        g_mapCount++;
    }
    fclose(f);
}

static int isReadable(uintptr_t p, size_t len) {
    for (int i = 0; i < g_mapCount; i++) {
        if (p >= g_mapStart[i] && p + len <= g_mapEnd[i]) {
            return 1;
        }
    }
    return 0;
}

static void dumpConvertRecord(int count, const void *navi, const void *csapa) {
    if (g_convertDump[0] == 0 || navi == 0 || csapa == 0) {
        return;
    }
    loadReadableMaps();
    /* 每 400 条清一次，避免无限增长 */
    const char *mode = (count > 0 && (count % 400) == 0) ? "wb" : "ab";
    FILE *f = fopen(g_convertDump, mode);
    if (f == 0) {
        return;
    }
    int magic = 0x44534356; /* DSCV */
    int hdr[6];
    hdr[0] = magic;
    hdr[1] = count;
    hdr[2] = (int) (uintptr_t) navi;
    hdr[3] = (int) ((uintptr_t) navi >> 32);
    hdr[4] = (int) (uintptr_t) csapa;
    hdr[5] = (int) ((uintptr_t) csapa >> 32);
    if (isReadable((uintptr_t) navi, 64)) {
        fwrite(hdr, sizeof(hdr), 1, f);
        unsigned char buf[DUMP_STRUCT_LEN];
        memset(buf, 0, sizeof(buf));
        memcpy(buf, navi, sizeof(buf));
        fwrite(buf, 1, sizeof(buf), f);
        memset(buf, 0, sizeof(buf));
        memcpy(buf, csapa, sizeof(buf));
        fwrite(buf, 1, sizeof(buf), f);
        /* 跟随一级指针：navi 和 csapa 各取前 FOLLOW_FIELDS 个 qword */
        int followCount = 0;
        long followCountPos = ftell(f);
        fwrite(&followCount, sizeof(followCount), 1, f);
        const unsigned char *bases[2];
        bases[0] = (const unsigned char *) navi;
        bases[1] = (const unsigned char *) csapa;
        for (int b = 0; b < FOLLOW_BASES; b++) {
            for (int k = 0; k < FOLLOW_FIELDS; k++) {
                uintptr_t v = *(const uintptr_t *) (bases[b] + k * 8);
                if (v < 0x1000 || (v & 0x7) != 0) {
                    continue;
                }
                if (!isReadable(v, FOLLOW_LEN)) {
                    continue;
                }
                int rec[4];
                rec[0] = b;
                rec[1] = k * 8;
                rec[2] = (int) (uintptr_t) v;
                rec[3] = (int) ((uintptr_t) v >> 32);
                fwrite(rec, sizeof(rec), 1, f);
                fwrite((const void *) v, 1, FOLLOW_LEN, f);
                followCount++;
            }
        }
        long endPos = ftell(f);
        fseek(f, followCountPos, SEEK_SET);
        fwrite(&followCount, sizeof(followCount), 1, f);
        fseek(f, endPos, SEEK_SET);
    }
    fclose(f);
}

static uintptr_t sapaConvertHook(void *thiz, void *navi, void *csapa) {
    if (g_convertTramp != 0) {
        return ((uintptr_t (*)(void *, void *, void *)) g_convertTramp)(thiz, navi, csapa);
    }
    int cnt = __sync_add_and_fetch(&g_convertCount, 1);
    if (cnt <= 3) {
        LOGW("convertHook #%d thiz=%p navi=%p csapa=%p", cnt, thiz, navi, csapa);
    }
    dumpConvertRecord(cnt, navi, csapa);
}

static int installConvertHook(const char *dumpPath) {
    if (g_convertInstalled) {
        return 1;
    }
    if (dumpPath != 0) {
        strncpy(g_convertDump, dumpPath, sizeof(g_convertDump) - 1);
    }
    void *h = dlopen("libautonavi.so", RTLD_NOW | RTLD_NOLOAD | RTLD_GLOBAL);
    if (h == 0) {
        h = dlopen("libautonavi.so", RTLD_NOW | RTLD_GLOBAL);
    }
    if (h == 0) {
        LOGW("dlopen libautonavi failed: %s", dlerror());
        return 0;
    }
    ModInfo2 mi;
    memset(&mi, 0, sizeof(mi));
    dl_iterate_phdr(findLibAutonavi, &mi);
    if (!mi.found || mi.base == 0) {
        LOGW("libautonavi not found");
        return 0;
    }
    uintptr_t target = mi.base + (uintptr_t) CONVERT_OFFSET;
    unsigned char *p = (unsigned char *) target;
    LOGW("libautonavi base=%p convert=%p insn=%08x %08x %08x %08x", (void *) mi.base,
         (void *) target, *(uint32_t *) p, *(uint32_t *) (p + 4),
         *(uint32_t *) (p + 8), *(uint32_t *) (p + 12));

    long page = sysconf(_SC_PAGESIZE);
    uintptr_t pageStart = target & ~(uintptr_t) (page - 1);
    if (mprotect((void *) pageStart, page, PROT_READ | PROT_WRITE | PROT_EXEC) != 0) {
        LOGW("mprotect target failed: %d", errno);
        return 0;
    }
    g_convertTramp = mmap(0, 64, PROT_READ | PROT_WRITE | PROT_EXEC,
                          MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (g_convertTramp == MAP_FAILED) {
        g_convertTramp = 0;
        LOGW("mmap trampoline failed");
        return 0;
    }
    unsigned char *t = (unsigned char *) g_convertTramp;
    memcpy(t, p, 16);
    uint32_t *t32 = (uint32_t *) (t + 16);
    t32[0] = 0x58000050;
    t32[1] = 0xD61F0200;
    *(uintptr_t *) (t + 24) = target + 16;

    uint32_t *pt = (uint32_t *) p;
    pt[0] = 0x58000050;
    pt[1] = 0xD61F0200;
    *(uintptr_t *) (p + 8) = (uintptr_t) sapaConvertHook;
    __builtin___clear_cache((char *) p, (char *) (p + 16));
    __builtin___clear_cache((char *) t, (char *) (t + 32));

    g_convertInstalled = 1;
    LOGW("installConvertHook ok target=%p tramp=%p", (void *) target, g_convertTramp);
    installFacilityTypeHook();
    return 1;
}

JNIEXPORT jboolean JNICALL
Java_com_dsheta_NativeBridge_nativeInstallConvertHook(JNIEnv *env, jclass clazz,
                                                      jstring dumpPath) {
    const char *path = dumpPath == 0 ? 0 : (*env)->GetStringUTFChars(env, dumpPath, 0);
    int ok = installConvertHook(path);
    if (path != 0) {
        (*env)->ReleaseStringUTFChars(env, dumpPath, path);
    }
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeConvertHookStats(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return g_convertCount;
}
