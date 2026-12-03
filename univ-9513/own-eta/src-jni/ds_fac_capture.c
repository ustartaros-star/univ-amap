/* 服务区设施类型抓取（安全，仅 void 函数）：
 *   convert(bl::NaviFacility&, CSAPAInfo&)      偏移 0xb158a8
 *   convertFacilityType(bl::NaviFacilityType&, int32_t&) 偏移 0xb219cc
 *
 * convert 进入时复位采集器；convertFacilityType 调用时记录 type/out；
 * convert 返回后把这一行的设施类型存入按 CSAPAInfo 指针区分的槽位（最多 2 行）。
 * 被 dstheta.c 包含。 */

#define CONV_OFF 0xb158a8ULL
#define CONV_FAC_OFF 0xb219ccULL

typedef struct FacRow {
    uintptr_t csapa;
    int types[8];
    int outs[8];
    int count;
    int valid;
} FacRow;

static FacRow g_facRows[2];
static int g_facCapturing = 0;
static int g_facSeqCount = 0;
static int g_facSeqTypes[8];
static int g_facSeqOuts[8];

static void *g_convTramp = 0;
static void *g_convFacTramp = 0;
static volatile int g_convHookReady = 0;
static volatile int g_convCallCount = 0;

static int findLibAutonavi2(struct dl_phdr_info *info, size_t size, void *data) {
    (void) size;
    ModInfo2 *mi = (ModInfo2 *) data;
    if (info->dlpi_name == 0 || strstr(info->dlpi_name, "libautonavi.so") == 0) {
        return 0;
    }
    mi->base = (uintptr_t) info->dlpi_addr;
    mi->found = 1;
    return 1;
}

static uintptr_t convFacHook(void *thiz, void *typeRef, void *outRef) {
    int typeVal = (typeRef != 0) ? *(int *) typeRef : -999;
    uintptr_t rv = 0;
    if (g_convFacTramp != 0) {
        rv = ((uintptr_t (*)(void *, void *)) g_convFacTramp)(thiz, typeRef);
    }
    int outVal = (outRef != 0) ? *(int *) outRef : -999;
    if (g_facCapturing && g_facSeqCount < 8) {
        g_facSeqTypes[g_facSeqCount] = typeVal;
        g_facSeqOuts[g_facSeqCount] = outVal;
        g_facSeqCount++;
    }
    return rv;
}

static uintptr_t convHook(void *thiz, void *navi, void *csapa) {
    g_facCapturing = 1;
    g_facSeqCount = 0;
    uintptr_t rv = 0;
    if (g_convTramp != 0) {
        rv = ((uintptr_t (*)(void *, void *)) g_convTramp)(thiz, navi);
    }
    g_facCapturing = 0;
    int cnt = __sync_add_and_fetch(&g_convCallCount, 1);
    uintptr_t key = (uintptr_t) csapa;
    int slot = -1;
    for (int i = 0; i < 2; i++) {
        if (g_facRows[i].valid && g_facRows[i].csapa == key) {
            slot = i;
        }
    }
    if (slot < 0) {
        for (int i = 0; i < 2; i++) {
            if (!g_facRows[i].valid) {
                slot = i;
                break;
            }
        }
        if (slot < 0) {
            slot = cnt & 1;
        }
    }
    if (slot >= 0 && g_facSeqCount >= 0) {
        g_facRows[slot].csapa = key;
        g_facRows[slot].count = g_facSeqCount;
        g_facRows[slot].valid = 1;
        for (int i = 0; i < g_facSeqCount && i < 8; i++) {
            g_facRows[slot].types[i] = g_facSeqTypes[i];
            g_facRows[slot].outs[i] = g_facSeqOuts[i];
        }
        if (cnt <= 5) {
            LOGW("convHook #%d slot=%d csapa=%p types=%d", cnt, slot, csapa, g_facSeqCount);
        }
    }
    return rv;
}

static int installFacilityCaptureHooks(void) {
    if (g_convHookReady) {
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
    dl_iterate_phdr(findLibAutonavi2, &mi);
    if (!mi.found) {
        return 0;
    }
    void *convert = (void *) (mi.base + (uintptr_t) CONV_OFF);
    void *facType = (void *) (mi.base + (uintptr_t) CONV_FAC_OFF);
    int ok = 0;
    ok += installInlineHook(convert, (void *) convHook, 4);
    ok += installInlineHook(facType, (void *) convFacHook, 5);
    g_convHookReady = ok > 0 ? 1 : 0;
    LOGW("installFacilityCaptureHooks ok=%d", ok);
    return g_convHookReady;
}

JNIEXPORT jboolean JNICALL
Java_com_dsheta_NativeBridge_nativeInstallFacilityHooks(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return installFacilityCaptureHooks() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jintArray JNICALL
Java_com_dsheta_NativeBridge_nativeGetFacilityTypes(JNIEnv *env, jclass clazz, jint slot) {
    if (slot < 0 || slot > 1) {
        return 0;
    }
    int n = g_facRows[slot].valid ? g_facRows[slot].count : 0;
    if (n > 8) {
        n = 8;
    }
    jintArray arr = (*env)->NewIntArray(env, n);
    if (arr != 0 && n > 0) {
        jint vals[8];
        for (int i = 0; i < n; i++) {
            vals[i] = g_facRows[slot].outs[i];
        }
        (*env)->SetIntArrayRegion(env, arr, 0, n, vals);
    }
    return arr;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeGetFacilityHookCalls(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return g_convCallCount;
}
