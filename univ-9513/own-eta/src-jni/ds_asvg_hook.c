extern char g_svgDir[512];
static void dumpSvgBuffer(const void *data, uint32_t len);


/* ---------- 辅助：CGString 解码 / 指针所在模块 ---------- */
typedef struct PtrModInfo {
    uintptr_t target;
    uintptr_t base;
    char name[128];
    int found;
} PtrModInfo;

static int findModuleOfPtr(struct dl_phdr_info *info, size_t size, void *data) {
    (void) size;
    PtrModInfo *mi = (PtrModInfo *) data;
    uintptr_t base = (uintptr_t) info->dlpi_addr;
    for (int i = 0; i < info->dlpi_phnum; i++) {
        const ElfW(Phdr) *ph = &info->dlpi_phdr[i];
        if (ph->p_type != PT_LOAD) {
            continue;
        }
        uintptr_t s = base + ph->p_vaddr;
        uintptr_t e = s + ph->p_memsz;
        if (mi->target >= s && mi->target < e) {
            mi->base = base;
            mi->found = 1;
            if (info->dlpi_name) {
                strncpy(mi->name, info->dlpi_name, sizeof(mi->name) - 1);
            }
            return 1;
        }
    }
    return 0;
}

static int g_mapInited2 = 0;

static void ensureMaps2(void) {
    if (!g_mapInited2) {
        g_mapInited2 = 1;
        loadReadableMaps();
    }
}

static void decodeCgString(uintptr_t cs, char *out, int cap) {
    out[0] = 0;
    if (cs == 0) {
        return;
    }
    ensureMaps2();
    for (int k = 0; k < 3; k++) {
        uintptr_t ptr = *(uintptr_t *) (cs + k * 8);
        if (ptr < 0x1000 || (ptr & 1) != 0) {
            continue;
        }
        if (!isReadable(ptr, 128)) {
            continue;
        }
        int ok = 0;
        int n = 0;
        for (int i = 0; i < 31 && n < cap - 1; i++) {
            unsigned short c = ((const unsigned short *) ptr)[i];
            if (c == 0) {
                ok = n > 1;
                break;
            }
            if (c >= 32 && c < 127) {
                out[n++] = (char) c;
                ok = 1;
            } else {
                ok = 0;
                break;
            }
        }
        out[n] = 0;
        if (ok) {
            return;
        }
    }
}

static void logModuleOf(void *ptr);
/* 多函数内联钩子（libGFrame 图像/ASVG 路径），用于定位主屏图标真正的加载入口。
 * 被 dstheta.c 包含。 */

typedef struct HookSlot {
    void *target;
    void *tramp;
    void *hook;
    int installed;
    volatile int count;
} HookSlot;

#define MAX_HOOKS 8


static HookSlot g_hooks[MAX_HOOKS];
static int g_hookCount = 0;

/* 通用内联钩子安装：复制 16 字节 + 跳转 */
static int installInlineHook(void *target, void *hook, int slot) {
    if (target == 0 || hook == 0 || slot < 0 || slot >= MAX_HOOKS) {
        return 0;
    }
    long page = sysconf(_SC_PAGESIZE);
    uintptr_t t = (uintptr_t) target;
    uintptr_t pageStart = t & ~(uintptr_t) (page - 1);
    if (mprotect((void *) pageStart, page, PROT_READ | PROT_WRITE | PROT_EXEC) != 0) {
        LOGW("hook mprotect failed slot=%d: %d", slot, errno);
        return 0;
    }
    void *tramp = mmap(0, 64, PROT_READ | PROT_WRITE | PROT_EXEC,
                       MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (tramp == MAP_FAILED) {
        return 0;
    }
    unsigned char *p = (unsigned char *) target;
    unsigned char *tr = (unsigned char *) tramp;
    memcpy(tr, p, 16);
    uint32_t *t32 = (uint32_t *) (tr + 16);
    t32[0] = 0x58000050;
    t32[1] = 0xD61F0200;
    *(uintptr_t *) (tr + 24) = (uintptr_t) target + 16;
    uint32_t *pt = (uint32_t *) p;
    pt[0] = 0x58000050;
    pt[1] = 0xD61F0200;
    *(uintptr_t *) (p + 8) = (uintptr_t) hook;
    __builtin___clear_cache((char *) p, (char *) (p + 16));
    __builtin___clear_cache((char *) tr, (char *) (tr + 32));
    g_hooks[slot].target = target;
    g_hooks[slot].tramp = tramp;
    g_hooks[slot].hook = hook;
    g_hooks[slot].installed = 1;
    g_hookCount++;
    LOGW("inline hook installed slot=%d target=%p tramp=%p", slot, target, tramp);
    return 1;
}

static void *hookTrampoline(int slot) {
    if (slot < 0 || slot >= MAX_HOOKS) {
        return 0;
    }
    return g_hooks[slot].tramp;
}

/* ---------------- 各钩子本体 ---------------- */
static volatile int g_loggedModule = 0;

static void logModuleOf(void *ptr) {
    if (g_loggedModule || ptr == 0) {
        return;
    }
    g_loggedModule = 1;
    PtrModInfo pm;
    memset(&pm, 0, sizeof(pm));
    pm.target = (uintptr_t) ptr;
    dl_iterate_phdr(findModuleOfPtr, &pm);
    if (pm.found) {
        LOGW("image data module: name=%s base=%p off=0x%llx", pm.name, (void *) pm.base,
             (unsigned long long) ((uintptr_t) ptr - pm.base));
    }
}

typedef uintptr_t (*ParserAsvgFn)(void *, void *, const void *, uint32_t,
                                 void *, void *, void *, void *);

static uintptr_t hookParserAsvg(void *thiz, void *name, const void *data, uint32_t len,
                          void *a4, void *a5, void *a6, void *a7) {
    int n = __sync_add_and_fetch(&g_hooks[0].count, 1);
    if (n <= 300) {
        char nm[64];
        decodeCgString((uintptr_t) name, nm, sizeof(nm));
        LOGW("img: parserAsvg name='%s' data=%p len=%u", nm, data, len);
        logModuleOf((void *) data);
    }
    return ((ParserAsvgFn) hookTrampoline(0))(thiz, name, data, len, a4, a5, a6, a7);
}

typedef uintptr_t (*GetSizeFn)(const void *, uint32_t, void *);

static uintptr_t hookGetSize(const void *data, uint32_t len, void *sizeRef,
                       void *a4, void *a5, void *a6, void *a7, void *a8) {
    (void) a4;
    (void) a5;
    (void) a6;
    (void) a7;
    (void) a8;
    int n = __sync_add_and_fetch(&g_hooks[1].count, 1);
    if (n <= 300) {
        LOGW("img: getSize data=%p len=%u", data, len);
        logModuleOf((void *) data);
    }
    return ((GetSizeFn) hookTrampoline(1))(data, len, sizeRef);
}

typedef uintptr_t (*LoadSvgFn)(void *, uint32_t, const void *, float, int, int, const void *);

static volatile int g_imgDumpCount = 0;

static void dumpRenderedImage(const void *retPtr, const float *sizeRef, int n) {
    if (sizeRef == 0 || g_svgDir[0] == 0) {
        return;
    }
    int w = (int) sizeRef[0];
    int h = (int) sizeRef[1];
    if (w <= 0 || h <= 0 || w > 512 || h > 512) {
        return;
    }
    LOGW("img: rendered size=%dx%d ret=%p", w, h, retPtr);
    if (retPtr == 0) {
        return;
    }
    ensureMaps2();
    if (!isReadable((uintptr_t) retPtr, 64)) {
        return;
    }
    /* 观察返回对象前 64 字节：找看起来像 像素缓冲(ptr,len) 的字段 */
    const uintptr_t *q = (const uintptr_t *) retPtr;
    for (int i = 0; i < 8; i++) {
        uintptr_t v = q[i];
        if (v < 0x1000 || (v & 3) != 0) {
            continue;
        }
        if (!isReadable(v, 64)) {
            continue;
        }
        uintptr_t v2 = *(const uintptr_t *) v;
        uintptr_t v3 = *(const uintptr_t *) (v + 8);
        LOGW("img: ret[%d]=%p v2=%p v3=%p", i, (void *) v, (void *) v2, (void *) v3);
        if (isReadable(v2, 64)) {
            uintptr_t len = *(const uintptr_t *) (v + 16);
            if (len >= (uintptr_t) (w * h * 2) && len <= (uintptr_t) (w * h * 4 + 64)) {
                char path[640];
                snprintf(path, sizeof(path), "%s/img_%03d_%dx%d.raw", g_svgDir,
                         __sync_add_and_fetch(&g_imgDumpCount, 1), w, h);
                FILE *f = fopen(path, "wb");
                if (f != 0) {
                    fwrite((const void *) v2, 1, (size_t) len, f);
                    fclose(f);
                    LOGW("img: dumped raw %s len=%llu", path, (unsigned long long) len);
                }
            }
        }
    }
}

static uintptr_t hookLoadSvg(void *out, uint32_t outLen, const void *size, float a4, int a5,
                            int a6, const void *paint, void *a8) {
    (void) a8;
    int n = __sync_add_and_fetch(&g_hooks[2].count, 1);
    if (n <= 300) {
        LOGW("img: loadSvgBuffer out=%p outLen=%u sizeRef=%p", out, outLen, size);
        logModuleOf(out);
    }
    dumpSvgBuffer(out, outLen);
    uintptr_t ret = ((LoadSvgFn) hookTrampoline(2))(out, outLen, size, a4, a5, a6, paint);
    dumpRenderedImage((const void *) ret, (const float *) size, n);
    return ret;
}


/* 第三个观察点：CGImageHelper::loadImageFromFile(const CGCacheString& path, bool, int, bool)
 * 只读取路径字符串并写日志，透传返回值。 */
static void logImagePath(const void *obj) {
    if (obj == 0 || g_svgDir[0] == 0) {
        return;
    }
    ensureMaps2();
    if (!isReadable((uintptr_t) obj, 32)) {
        return;
    }
    char nm[256];
    decodeCgString((uintptr_t) obj, nm, sizeof(nm));
    if (nm[0] == 0) {
        return;
    }
    static volatile int logged = 0;
    if (__sync_add_and_fetch(&logged, 1) > 500) {
        return;
    }
    char path[768];
    snprintf(path, sizeof(path), "%s/imgpath.log", g_svgDir);
    FILE *f = fopen(path, "ab");
    if (f != 0) {
        fwrite(nm, 1, strlen(nm), f);
        fwrite("\n", 1, 1, f);
        fclose(f);
    }
}

static uintptr_t hookLoadImageFromFile(void *path, void *a2, void *a3, void *a4) {
    logImagePath(path);
    if (g_hooks[3].tramp != 0) {
        return ((uintptr_t (*)(void *, void *, void *, void *)) g_hooks[3].tramp)(path, a2, a3, a4);
    }
    return 0;
}


/* 观察 CGDNSkinMgr::prepareLoadSkinAttr(CGAttributes*, std::map<int,int>&)
 * 只读遍历 map，记录 skin 属性 id -> 真实资源 id。 */
static void writeSkinPairs(FILE *f, uintptr_t mapPtr, int mode) {
    uintptr_t m = mapPtr;
    uintptr_t endNode = 0;
    uintptr_t root = 0;
    int vOff = 0x20;
    if (mode == 0) {
        endNode = m + 0x08;
        root = *(uintptr_t *) (endNode + 0x00);
        vOff = 0x20;
    } else if (mode == 1) {
        endNode = m + 0x10;
        root = *(uintptr_t *) (endNode + 0x00);
        vOff = 0x28;
    } else {
        endNode = m + 0x00;
        root = *(uintptr_t *) (m + 0x00);
        vOff = 0x20;
    }
    int n = 0;
    uintptr_t cur = root;
    fprintf(f, "MODE %d end=%p root=%p\n", mode, (void *) endNode, (void *) root);
    while (cur != 0 && n < 4096) {
        if (!isReadable(cur, 0x40)) break;
        uintptr_t left = *(uintptr_t *) (cur + 0x00);
        if (left != 0) { cur = left; continue; }
        while (cur != 0 && n < 4096) {
            if (!isReadable(cur, 0x40)) break;
            int k = *(int *) (cur + vOff);
            int v = *(int *) (cur + vOff + 4);
            fprintf(f, "%d %d\n", k, v);
            n++;
            uintptr_t right = *(uintptr_t *) (cur + 0x08);
            if (right != 0) { cur = right; break; }
            uintptr_t parent = *(uintptr_t *) (cur + 0x10);
            if (parent == endNode) { cur = 0; break; }
            cur = parent;
        }
    }
    fprintf(f, "MODE %d nodes=%d\n", mode, n);
}


static void dumpObj(FILE *f, const char *tag, uintptr_t ptr) {
    unsigned char buf[0x60];
    if (!isReadable(ptr, 0x60)) return;
    memcpy(buf, (const void *) ptr, 0x60);
    fprintf(f, "OBJDUMP %s %p ", tag, (void *) ptr);
    for (int i = 0; i < 0x60; i++) fprintf(f, "%02x", buf[i]);
    fprintf(f, "\n");
}

static void dumpSkinMap(void *mapPtr) {
    if (mapPtr == 0) return;
    ensureMaps2();
    if (!isReadable((uintptr_t) mapPtr, 0x80)) return;
    char path[768];
    snprintf(path, sizeof(path), "%s/skinmap.log", g_svgDir);
    FILE *f = fopen(path, "ab");
    if (f == 0) return;
    fprintf(f, "SKINRAW map=%p\n", mapPtr);
    for (int q = 0; q < 0x80; q += 8) {
        uintptr_t val = *(uintptr_t *) (((const unsigned char *) mapPtr) + q);
        if (val < 0x1000 || !isReadable(val, 64)) {
            continue;
        }
        char nm[128];
        decodeCgString(val, nm, sizeof(nm));
        fprintf(f, "SKINSTR %02x ptr=%p str16=%s\n", q, (void *) val, nm);
        char u8[96];
        memset(u8, 0, sizeof(u8));
        int k = 0;
        const unsigned char *b = (const unsigned char *) val;
        for (int i = 0; i < 90 && k < 90; i++) {
            unsigned char c = b[i];
            if (c == 0) break;
            if (c >= 32 && c < 127) { u8[k++] = (char) c; }
            else { k = 0; break; }
        }
        if (k > 2) {
            fprintf(f, "SKINSTR8 %02x ptr=%p str8=%s\n", q, (void *) val, u8);
        }
    }

    const unsigned char *raw = (const unsigned char *) mapPtr;
    for (int i = 0; i < 0x80; i += 4) {
        unsigned int w = 0;
        memcpy(&w, raw + i, 4);
        fprintf(f, "%02x:%08x\n", i, w);
    }
    for (int mode = 0; mode < 3; mode++) {
        writeSkinPairs(f, (uintptr_t) mapPtr, mode);
    }
    for (int q = 0; q < 0x80; q += 8) {
        uintptr_t val = *(uintptr_t *) (((const unsigned char *) mapPtr) + q);
        if (val >= 0x1000 && isReadable(val, 0x60)) {
            dumpObj(f, "M", val);
        }
    }
    fclose(f);
    LOGW("skinmap raw dumped map=%p", mapPtr);
}

static void skinAttrHook(void *thiz, void *attrs, void *map) {
    dumpSkinMap(map);
    if (g_hooks[4].tramp != 0) {
        ((void (*)(void *, void *, void *)) g_hooks[4].tramp)(thiz, attrs, map);
    }
}

static int installImageHooks(void) {
    if (g_hookCount > 0) {
        return 1;
    }
    void *h = dlopen("libGFrame.so", RTLD_NOW | RTLD_NOLOAD | RTLD_GLOBAL);
    if (h == 0) {
        h = dlopen("libGFrame.so", RTLD_NOW | RTLD_GLOBAL);
    }
    if (h == 0) {
        LOGW("dlopen libGFrame failed: %s", dlerror());
        return 0;
    }
    void *p1 = dlsym(h, "_ZN9GNS_FRAME13CGImageHelper10parserAsvgERK8CGStringPKhjRN3GPI6CGSizeERPhR12EGColorType_Rb");
    void *p2 = dlsym(h, "_ZN9GNS_FRAME13CGImageHelper24getImageSizeByAsvgBufferEPKhjRN3GPI6CGSizeE");
    void *p3 = dlsym(h, "_ZN9GNS_FRAME13CGImageHelper42loadImageBufferFromSvgBufferAndInjectStyleEPhjRKN3GPI6CGSizeEfibRKN8GNS_ASVG13svgPaintData_E");
    LOGW("image symbols: parserAsvg=%p getSize=%p loadSvg=%p", p1, p2, p3);
    int ok = 0;
    if (p1) ok += installInlineHook(p1, (void *) hookParserAsvg, 0);
    if (p2) ok += installInlineHook(p2, (void *) hookGetSize, 1);
    if (p3) ok += installInlineHook(p3, (void *) hookLoadSvg, 2);
    void *p4 = dlsym(h, "_ZN9GNS_FRAME13CGImageHelper17loadImageFromFileERKNS_13CGCacheStringEbib");
    if (p4) ok += installInlineHook(p4, (void *) hookLoadImageFromFile, 3);
    void *p5 = dlsym(h, "_ZN9GNS_FRAME11CGDNSkinMgr19prepareLoadSkinAttrEPNS_12CGAttributesERNSt6__ndk13mapIiiNS3_4lessIiEENS3_9allocatorINS3_4pairIKiiEEEEEE");
    if (p5) ok += installInlineHook(p5, (void *) skinAttrHook, 4);
    LOGW("skin hook target=%p", p5);
    LOGW("installImageHooks done ok=%d", ok);
    return ok > 0 ? 1 : 0;
}

JNIEXPORT jboolean JNICALL
Java_com_dsheta_NativeBridge_nativeInstallAsvgHook(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return installImageHooks() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeAsvgHookStats(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    int total = 0;
    for (int i = 0; i < MAX_HOOKS; i++) {
        total += g_hooks[i].count;
    }
    return total;
}
