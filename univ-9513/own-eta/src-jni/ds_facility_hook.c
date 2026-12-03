/* convertFacilityType 钩子：hmi::CFillSAPAItem::convertFacilityType(bl::NaviFacilityType&, int32_t&)
 * 偏移 0xb219cc（libautonavi.so）。被 dstheta.c 包含。 */

#define CONVERT_FACILITY_TYPE_OFFSET 0xb219ccULL

typedef void (*FacilityTypeFn)(void *thiz, void *typeRef, void *outRef);

static void *g_facTramp = 0;
static volatile int g_facCount = 0;
static volatile int g_facInstalled = 0;

static void facilityTypeHook(void *thiz, void *typeRef, void *outRef) {
    int typeVal = (typeRef != 0) ? *(int *) typeRef : -999;
    if (g_facTramp != 0) {
        ((FacilityTypeFn) g_facTramp)(thiz, typeRef, outRef);
    }
    int outVal = (outRef != 0) ? *(int *) outRef : -999;
    int n = __sync_add_and_fetch(&g_facCount, 1);
    if (n <= 300) {
        LOGW("facility type=%d out=%d n=%d", typeVal, outVal, n);
    }
}

static int installFacilityTypeHook(void) {
    if (g_facInstalled) {
        return 1;
    }
    void *h = dlopen("libautonavi.so", RTLD_NOW | RTLD_NOLOAD | RTLD_GLOBAL);
    if (h == 0) {
        h = dlopen("libautonavi.so", RTLD_NOW | RTLD_GLOBAL);
    }
    if (h == 0) {
        return 0;
    }
    ModInfo2 mi;
    memset(&mi, 0, sizeof(mi));
    dl_iterate_phdr(findLibAutonavi, &mi);
    if (!mi.found || mi.base == 0) {
        return 0;
    }
    uintptr_t target = mi.base + (uintptr_t) CONVERT_FACILITY_TYPE_OFFSET;
    unsigned char *p = (unsigned char *) target;
    LOGW("convertFacilityType=%p insn=%08x %08x %08x %08x", (void *) target,
         *(uint32_t *) p, *(uint32_t *) (p + 4), *(uint32_t *) (p + 8),
         *(uint32_t *) (p + 12));
    long page = sysconf(_SC_PAGESIZE);
    uintptr_t pageStart = target & ~(uintptr_t) (page - 1);
    if (mprotect((void *) pageStart, page, PROT_READ | PROT_WRITE | PROT_EXEC) != 0) {
        LOGW("mprotect fac failed: %d", errno);
        return 0;
    }
    g_facTramp = mmap(0, 64, PROT_READ | PROT_WRITE | PROT_EXEC,
                      MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (g_facTramp == MAP_FAILED) {
        g_facTramp = 0;
        return 0;
    }
    unsigned char *t = (unsigned char *) g_facTramp;
    memcpy(t, p, 16);
    uint32_t *t32 = (uint32_t *) (t + 16);
    t32[0] = 0x58000050;
    t32[1] = 0xD61F0200;
    *(uintptr_t *) (t + 24) = target + 16;
    uint32_t *pt = (uint32_t *) p;
    pt[0] = 0x58000050;
    pt[1] = 0xD61F0200;
    *(uintptr_t *) (p + 8) = (uintptr_t) facilityTypeHook;
    __builtin___clear_cache((char *) p, (char *) (p + 16));
    __builtin___clear_cache((char *) t, (char *) (t + 32));
    g_facInstalled = 1;
    LOGW("installFacilityTypeHook ok target=%p tramp=%p", (void *) target, g_facTramp);
    return 1;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeFacilityTypeHookStats(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return g_facCount;
}
