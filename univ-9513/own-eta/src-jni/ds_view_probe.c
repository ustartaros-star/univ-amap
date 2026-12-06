/* ds_view_probe.c — 主/副屏地图"视野锁定"（比例尺/俯仰）+ 稳定性加固（v250）
 *
 * 逆向要点（libhsl.so，高德 9.5.0.600013 飞屏包）：
 *   hsl::MapViewBaseImpl 接口（vptr = vtable 符号 + 0x10，接口偏移 = 符号偏移 - 0x10）：
 *     vptr+0x318 GetMaxScale() -> float        （最大 level）
 *     vptr+0x320 GetMinScale() -> float        （最小 level）
 *     vptr+0x2d8 GetMaxPitchAngle() -> float
 *     vptr+0x2e0 GetMinPitchAngle() -> float
 *     vptr+0x328 GetZoomLevel() -> float
 *     vptr+0x358 SetZoomLevel(float, bool×5, bl::CameraOption*)   （x8 传返回结构体）
 *     vptr+0x388 SetPitchAngle(float, bool×4, bl::CameraOption*)
 *     vptr+0x778 IsDynamicLevelLock() -> bool
 *     vptr+0x780 SetDynamicLevelLock(bool,bool,bool)
 *   engine 1 = 主屏地图，engine 5 = 副屏（仪表）地图；
 *   hsl::HSL::GetMapViewHandle(bl::MapEngineID) 取对象；
 *   hmi::CNaviComponentBase::AdjustGuideDynamicLevel()（libautonavi 0xc1a330）每帧调 level/pitch。
 *
 * v250 稳定性加固（针对启动后 libCommon 主线程 SIGSEGV）：
 *   - 目标 level/pitch 一律按引擎 min/max 夹紧（22 级超过引擎上限 20 时会无限重试，v249 会每 700ms 打一次引擎）；
 *   - 看门狗线程启动先等 6s、周期放慢到 1.5s；
 *   - 连续多次纠偏无效 → 暂停 20s（避免启动/切换阶段高频调用引擎）；
 *   - 动态级别锁最多每 4 个周期补一次；
 *   - 副屏引擎扫描限次数（引擎 5 优先，全扫描最多 2 次），避免反复调用 GetMapViewHandle 创建/扰动引擎。
 */
#include <stdint.h>
#include <math.h>
#include <pthread.h>

#define AUTONAVI_ADJ_DYN_LEVEL  0xc1a330UL

static void *g_trampViewAdjDyn = 0;
static volatile int g_viewAdjDynCalls = 0;
static volatile int g_viewProbesDone = 0;
static volatile int g_viewLock = 0;
static volatile float g_viewLevel = -1.0f;
static volatile float g_viewPitch = -1.0f;
static volatile int g_viewAppliedCount = 0;
static void *g_viewLastMapView = 0;
static void *g_viewLastGuideOp = 0;
static volatile float g_viewLastNativeLevel = -1.0f;

static void viewLog(const char *fmt, ...) {
    char buf[256];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    __android_log_print(ANDROID_LOG_WARN, "DshView", "%s", buf);
    dshLogWrite("View", "%s", buf);
}

/* ---------- 可读内存检查（每次重新读 /proc/self/maps，避免旧缓存） ---------- */
#define VIEW_MAX_MAPS 2600
static uintptr_t g_viewMapStart[VIEW_MAX_MAPS];
static uintptr_t g_viewMapEnd[VIEW_MAX_MAPS];
static int g_viewMapCount = 0;

static void viewLoadMaps(void) {
    g_viewMapCount = 0;
    FILE *f = fopen("/proc/self/maps", "r");
    if (f == 0) {
        return;
    }
    char line[512];
    while (fgets(line, sizeof(line), f) != 0 && g_viewMapCount < VIEW_MAX_MAPS) {
        unsigned long long s = 0, e = 0;
        char perms[8];
        if (sscanf(line, "%llx-%llx %7s", &s, &e, perms) != 3) {
            continue;
        }
        if (perms[0] != 'r') {
            continue;
        }
        g_viewMapStart[g_viewMapCount] = (uintptr_t) s;
        g_viewMapEnd[g_viewMapCount] = (uintptr_t) e;
        g_viewMapCount++;
    }
    fclose(f);
}

static int viewReadable(uintptr_t p, size_t len) {
    if (g_viewMapCount == 0) {
        viewLoadMaps();
    }
    for (int i = 0; i < g_viewMapCount; i++) {
        if (p >= g_viewMapStart[i] && p + len <= g_viewMapEnd[i]) {
            return 1;
        }
    }
    return 0;
}

/* ---------- 模块基址 ---------- */
typedef struct ViewBaseFind {
    uintptr_t target;
    uintptr_t base;
    int found;
} ViewBaseFind;

static int findModuleOfAddrCb(struct dl_phdr_info *info, size_t size, void *data) {
    (void) size;
    ViewBaseFind *bf = (ViewBaseFind *) data;
    uintptr_t base = (uintptr_t) info->dlpi_addr;
    for (int i = 0; i < info->dlpi_phnum; i++) {
        const ElfW(Phdr) *ph = &info->dlpi_phdr[i];
        if (ph->p_type != PT_LOAD) {
            continue;
        }
        uintptr_t s = base + ph->p_vaddr;
        uintptr_t e = s + ph->p_memsz;
        if (bf->target >= s && bf->target < e) {
            bf->base = base;
            bf->found = 1;
            return 1;
        }
    }
    return 0;
}

static uintptr_t moduleBaseOf(const void *addr) {
    if (addr == 0) {
        return 0;
    }
    ViewBaseFind bf;
    memset(&bf, 0, sizeof(bf));
    bf.target = (uintptr_t) addr;
    dl_iterate_phdr(findModuleOfAddrCb, &bf);
    return bf.found ? bf.base : 0;
}

/* ---------- 接口调用（CameraOption 返回值按 ABI 用 x8 传 sret，声明 128 字节结构） ---------- */
typedef struct ViewCamOpt {
    unsigned char pad[128];
} ViewCamOpt;

typedef ViewCamOpt (*ViewSetLevelFn)(void *self, float level, int b1, int b2, int b3,
                                     int b4, int b5, void *cam);
typedef ViewCamOpt (*ViewSetPitchFn)(void *self, float pitch, int b1, int b2, int b3,
                                     int b4, void *cam);
typedef float (*ViewGetFloatFn)(void *self);
typedef int (*ViewGetBoolFn)(void *self);

static void *viewVtable(void *obj) {
    if (obj == 0 || !viewReadable((uintptr_t) obj, 8)) {
        return 0;
    }
    void *vt = *(void **) obj;
    if (vt == 0 || !viewReadable((uintptr_t) vt, 0x3a0)) {
        return 0;
    }
    return vt;
}

static void *viewFn(void *obj, int off) {
    void *vt = viewVtable(obj);
    if (vt == 0) {
        return 0;
    }
    return *(void **) ((char *) vt + off);
}

static int viewIsMapView(void *obj) {
    void *f328 = viewFn(obj, 0x328);
    void *f358 = viewFn(obj, 0x358);
    if (f328 == 0 || f358 == 0) {
        return 0;
    }
    return moduleBaseOf(f328) != 0 && moduleBaseOf(f358) != 0;
}

static float viewGetLevel(void *mv) {
    void *f = viewFn(mv, 0x328);
    return (f != 0) ? ((ViewGetFloatFn) f)(mv) : -1.0f;
}

static float viewGetMaxLevel(void *mv) {
    void *f = viewFn(mv, 0x318);
    return (f != 0 && moduleBaseOf(f) != 0) ? ((ViewGetFloatFn) f)(mv) : 0.0f;
}

static float viewGetMinLevel(void *mv) {
    void *f = viewFn(mv, 0x320);
    return (f != 0 && moduleBaseOf(f) != 0) ? ((ViewGetFloatFn) f)(mv) : 0.0f;
}

static float viewGetMaxPitch(void *mv) {
    void *f = viewFn(mv, 0x2d8);
    return (f != 0 && moduleBaseOf(f) != 0) ? ((ViewGetFloatFn) f)(mv) : 0.0f;
}

static float viewGetMinPitch(void *mv) {
    void *f = viewFn(mv, 0x2e0);
    return (f != 0 && moduleBaseOf(f) != 0) ? ((ViewGetFloatFn) f)(mv) : 0.0f;
}

static float viewClampLevel(void *mv, float want) {
    if (want < 0.0f) {
        return want;
    }
    float mx = viewGetMaxLevel(mv);
    float mn = viewGetMinLevel(mv);
    if (mx > 0.5f && want > mx) {
        return mx;
    }
    if (mn > 0.5f && want < mn) {
        return mn;
    }
    return want;
}

static float viewClampPitch(void *mv, float want) {
    if (want < 0.0f) {
        return want;
    }
    float mx = viewGetMaxPitch(mv);
    float mn = viewGetMinPitch(mv);
    if (mx > 0.5f && want > mx) {
        return mx;
    }
    if (mn > 0.5f && want < mn) {
        return mn;
    }
    return want;
}

static void viewSetLevel(void *mv, float level) {
    void *f = viewFn(mv, 0x358);
    if (f == 0) {
        return;
    }
    ViewCamOpt out = ((ViewSetLevelFn) f)(mv, level, 0, 1, 1, 0, 1, 0);
    (void) out;
}

static void viewSetPitch(void *mv, float pitch) {
    void *f = viewFn(mv, 0x388);
    if (f == 0) {
        return;
    }
    ViewCamOpt out = ((ViewSetPitchFn) f)(mv, pitch, 0, 1, 1, 1, 0);
    (void) out;
}

static void viewSetDynamicLock(void *mv, int enable) {
    void *f = viewFn(mv, 0x780);
    if (f == 0 || moduleBaseOf(f) == 0) {
        return;
    }
    ((void (*)(void *, int, int, int)) f)(mv, enable ? 1 : 0, enable ? 1 : 0, 0);
}

static int viewGetDynamicLock(void *mv) {
    void *f = viewFn(mv, 0x778);
    if (f == 0 || moduleBaseOf(f) == 0) {
        return -1;
    }
    return ((ViewGetBoolFn) f)(mv);
}

/* ---------- GuideLayerImpl::SetDynamicLevelLock(bool) ---------- */
static void *viewGetGuideHandle(void) {
    void *h = dlopen("libhsl.so", RTLD_NOW | RTLD_NOLOAD | RTLD_GLOBAL);
    if (h == 0) {
        h = dlopen("libhsl.so", RTLD_NOW | RTLD_GLOBAL);
    }
    if (h == 0) {
        return 0;
    }
    typedef void *(*GetGuideFn)(void);
    GetGuideFn fn = (GetGuideFn) dlsym(h, "_ZN3hsl3HSL14GetGuideHandleEv");
    return (fn != 0) ? fn() : 0;
}

static int viewIsGuideLayer(void *g) {
    if (g == 0 || !viewReadable((uintptr_t) g, 8)) {
        return 0;
    }
    void *vt = *(void **) g;
    uintptr_t base = libBase("libhsl.so");
    return (vt != 0 && base != 0 && (uintptr_t) vt - base == 0xd55aa0UL);
}

static int viewGuideLockState = -1;

static void viewSetGuideLock(int enable) {
    void *g = viewGetGuideHandle();
    if (!viewIsGuideLayer(g)) {
        return;
    }
    void *vt = *(void **) g;
    void *fn = *(void **) ((char *) vt + 0x58);
    if (fn == 0 || moduleBaseOf(fn) == 0) {
        return;
    }
    ((void (*)(void *, int)) fn)(g, enable ? 1 : 0);
    viewGuideLockState = enable ? 1 : 0;
}

/* 主屏应用：夹紧后设置 */
static void viewApplyTo(void *mv) {
    if (mv == 0 || !viewIsMapView(mv)) {
        return;
    }
    if (g_viewLock) {
        viewSetDynamicLock(mv, 1);
        viewSetGuideLock(1);
    }
    /* 引擎未就绪（启动早期 max<=0 或当前 level 无效）时不要设置，交给主线程 tick 重试 */
    if (viewGetMaxLevel(mv) <= 0.5f || viewGetLevel(mv) < 0.0f) {
        return;
    }
    float wantLevel = viewClampLevel(mv, g_viewLevel);
    float wantPitch = viewClampPitch(mv, g_viewPitch);
    if (wantLevel >= 0.0f) {
        viewSetLevel(mv, wantLevel);
    }
    if (wantPitch >= 0.0f) {
        viewSetPitch(mv, wantPitch);
    }
    g_viewLastMapView = mv;
    float lv = viewGetLevel(mv);
    if (lv >= 0.0f) {
        g_viewLastNativeLevel = lv;
    }
    g_viewAppliedCount++;
}

/* ---------- GetMapViewHandle ---------- */
static void *g_viewGetHandleFn = 0;

static void *viewGetMapViewHandleById(int engineId) {
    if (g_viewGetHandleFn == 0) {
        void *h = dlopen("libhsl.so", RTLD_NOW | RTLD_NOLOAD | RTLD_GLOBAL);
        if (h == 0) {
            h = dlopen("libhsl.so", RTLD_NOW | RTLD_GLOBAL);
        }
        if (h == 0) {
            return 0;
        }
        g_viewGetHandleFn = dlsym(h, "_ZN3hsl3HSL16GetMapViewHandleEN2bl11MapEngineIDE");
        if (g_viewGetHandleFn == 0) {
            return 0;
        }
    }
    typedef void *(*GetHandleFn)(int);
    return ((GetHandleFn) g_viewGetHandleFn)(engineId);
}

static void *viewGetMapViewHandle(void) {
    return viewGetMapViewHandleById(1);
}

/* 副屏地图（engine 5）：优先直取 engine 5；全扫描最多 2 次（避免反复扰动引擎） */
static volatile int g_instEngineId = -1;
static volatile int g_instScanTries = 0;
static volatile int g_instScanLoops = 0;

static void *viewFindInstMapView(void) {
    /* v251：只取 engine 5（副屏），不再扫描其它 engine id。
       启动阶段反复调用 GetMapViewHandle(2..15) 会扰动地图引擎，曾导致主线程崩溃。 */
    if (g_instEngineId >= 0 && g_instEngineId != 5) {
        g_instEngineId = -1;
    }
    void *mv = viewGetMapViewHandleById(5);
    if (mv != 0 && viewIsMapView(mv)) {
        if (g_instEngineId != 5) {
            g_instEngineId = 5;
            viewLog("inst mapView engine=5 mv=%p lv=%.3f", mv, viewGetLevel(mv));
        }
        return mv;
    }
    g_instEngineId = -1;
    return 0;
}

/* ---------- 看门狗线程 ---------- */
static volatile int g_viewWatchStarted = 0;
static volatile int g_viewWatchReapplied = 0;
static volatile int g_viewWatchRelock = 0;
static volatile int g_viewWatchLoops = 0;
static volatile int g_viewWatchGaveUp = 0;
static volatile int g_instLock = 0;
static volatile float g_instLevel = -1.0f;
static volatile float g_instPitch = -1.0f;
static volatile int g_instApplied = 0;
static volatile int g_instWatchReapply = 0;
static volatile int g_viewPitchTicks = 0;   /* v306 */
static volatile int g_instPitchTicks = 0;   /* v306 */

static int viewApplyInst(void) {
    void *imv = viewFindInstMapView();
    if (imv == 0) {
        return 0;
    }
    if (viewGetMaxLevel(imv) <= 0.5f || viewGetLevel(imv) < 0.0f) {
        return 0;
    }
    float wantLevel = viewClampLevel(imv, g_instLevel);
    float wantPitch = viewClampPitch(imv, g_instPitch);
    if (wantLevel >= 0.0f) {
        viewSetLevel(imv, wantLevel);
    }
    if (wantPitch >= 0.0f) {
        viewSetPitch(imv, wantPitch);
    }
    viewSetDynamicLock(imv, 1);
    g_instApplied++;
    return 1;
}

/* v250b：不再从后台线程调用引擎（曾导致主线程 libCommon SIGSEGV）。
   改为 Java 主线程定时调用 nativeViewTick/nativeInstTick（单次、夹紧、无循环）。 */
static void *viewWatchThread(void *arg) {
    (void) arg;
    viewLog("viewWatch thread disabled (main-thread tick mode)");
    return 0;
}

static void viewEnsureWatch(void) {
    /* v250b: 线程看门狗已停用，改为主线程 tick（见 nativeViewTick/nativeInstTick） */
    g_viewWatchStarted = 1;
}

/* libautonavi: CNaviComponentBase::AdjustGuideDynamicLevel()：自适应缩放被我们锁定时也按夹紧值覆盖 */
__attribute__((noinline))
static volatile long long g_viewLastApplyMs = 0;

static long long viewNowMs(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (long long) ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}

static void viewAdjDynHook(void *thiz) {
    __sync_add_and_fetch(&g_viewAdjDynCalls, 1);
    if (g_trampViewAdjDyn != 0) {
        ((void (*)(void *)) g_trampViewAdjDyn)(thiz);
    }
    if (thiz == 0 || !viewReadable((uintptr_t) thiz + 0x2b8, 0x18)) {
        return;
    }
    void *guideOp = *(void **) ((char *) thiz + 0x2b8);
    void *mapView = *(void **) ((char *) thiz + 0x2c8);
    if (guideOp != 0) {
        g_viewLastGuideOp = guideOp;
    }
    if (g_viewLock && mapView != 0) {
        long long now = viewNowMs();
        if (now - g_viewLastApplyMs < 1000) {
            return;
        }
        g_viewLastApplyMs = now;
        viewApplyTo(mapView);
    }
}

/* ---------- JNI ---------- */
JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeViewLockSet(JNIEnv *env, jclass clazz,
                                               jint lock, jfloat level, jfloat pitch) {
    (void) env;
    (void) clazz;
    g_viewLock = lock != 0 ? 1 : 0;
    g_viewLevel = level;
    g_viewPitch = pitch;
    viewLog("viewLockSet lock=%d level=%.3f pitch=%.3f", g_viewLock, g_viewLevel, g_viewPitch);
    viewEnsureWatch();
    void *mv = viewGetMapViewHandle();
    if (g_viewLock) {
        if (mv != 0 && viewIsMapView(mv)) {
            viewApplyTo(mv);
            viewLog("applied: targetLv=%.3f (engine max=%.2f) nowLv=%.3f",
                    viewClampLevel(mv, g_viewLevel), viewGetMaxLevel(mv),
                    g_viewLastNativeLevel);
        } else {
            viewLog("apply deferred (map not ready)");
        }
    } else {
        if (mv != 0 && viewIsMapView(mv)) {
            viewSetDynamicLock(mv, 0);
        }
        viewSetGuideLock(0);
    }
}

JNIEXPORT jfloat JNICALL
Java_com_dsheta_NativeBridge_nativeViewGetLevel(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    void *mv = viewGetMapViewHandle();
    if (mv == 0 || !viewIsMapView(mv)) {
        return -1.0f;
    }
    return viewGetLevel(mv);
}

JNIEXPORT jboolean JNICALL
Java_com_dsheta_NativeBridge_nativeInstLockSet(JNIEnv *env, jclass clazz,
                                               jint lock, jfloat level, jfloat pitch) {
    (void) env;
    (void) clazz;
    g_instLock = lock != 0 ? 1 : 0;
    g_instLevel = level;
    g_instPitch = pitch;
    viewLog("instLockSet lock=%d level=%.3f pitch=%.3f", g_instLock, g_instLevel, g_instPitch);
    viewEnsureWatch();
    void *imv = viewFindInstMapView();
    if (imv == 0) {
        viewLog("instLockSet: inst mapView not found");
        return JNI_FALSE;
    }
    if (g_instLock) {
        viewApplyInst();
        dshCrumb("N.instLock", (int) (g_instLevel * 10.0f));
        viewLog("instLock applied engine=%d targetLv=%.3f (max=%.2f) nowLv=%.3f pitch=%.3f",
                g_instEngineId, viewClampLevel(imv, g_instLevel), viewGetMaxLevel(imv),
                viewGetLevel(imv), viewClampPitch(imv, g_instPitch));
    } else {
        viewSetDynamicLock(imv, 0);
    }
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeViewLogStats(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    void *mv = viewGetMapViewHandle();
    float lv = (mv != 0 && viewIsMapView(mv)) ? viewGetLevel(mv) : -1.0f;
    int dynLock = (mv != 0 && viewIsMapView(mv)) ? viewGetDynamicLock(mv) : -1;
    void *imv = viewFindInstMapView();
    float instLv = (imv != 0 && viewIsMapView(imv)) ? viewGetLevel(imv) : -1.0f;
    viewLog("stats: lock=%d targetLv=%.3f targetPitch=%.3f applied=%d loops=%d reapply=%d "
            "relock=%d nowLv=%.3f dynLock=%d",
            g_viewLock, g_viewLevel, g_viewPitch, g_viewAppliedCount, g_viewWatchLoops,
            g_viewWatchReapplied, g_viewWatchRelock, lv, dynLock);
    viewLog("instStats: lock=%d engine=%d targetLv=%.3f targetPitch=%.3f nowLv=%.3f "
            "applied=%d reapply=%d",
            g_instLock, g_instEngineId, g_instLevel, g_instPitch, instLv,
            g_instApplied, g_instWatchReapply);
}

JNIEXPORT jboolean JNICALL
Java_com_dsheta_NativeBridge_nativeInstallViewProbe(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    uintptr_t base = libBase("libautonavi.so");
    if (base == 0) {
        viewLog("installViewProbe: libautonavi base not found");
        return JNI_FALSE;
    }
    void *target = (void *) (base + AUTONAVI_ADJ_DYN_LEVEL);
    if (laneHookPatch(target, (void *) viewAdjDynHook, "adjGuideDynamicLevel")) {
        g_trampViewAdjDyn = g_laneHooks[g_laneHookCount - 1].tramp;
        viewLog("installViewProbe ok target=%p", target);
        return JNI_TRUE;
    }
    viewLog("installViewProbe: patch failed");
    return JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeViewProbe(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    if (g_viewProbesDone) {
        return;
    }
    g_viewProbesDone = 1;
    uintptr_t hslBase = libBase("libhsl.so");
    void *mv1 = viewGetMapViewHandle();
    if (mv1 != 0 && viewIsMapView(mv1)) {
        viewLog("probe main mv=%p lv=%.3f min=%.2f max=%.2f dynLock=%d", mv1,
                viewGetLevel(mv1), viewGetMinLevel(mv1), viewGetMaxLevel(mv1),
                viewGetDynamicLock(mv1));
    }
    void *imv = viewFindInstMapView();
    if (imv != 0) {
        viewLog("probe inst engine=%d mv=%p lv=%.3f min=%.2f max=%.2f", g_instEngineId, imv,
                viewGetLevel(imv), viewGetMinLevel(imv), viewGetMaxLevel(imv));
    }
    (void) hslBase;
}

/* 启动阶段专用：只记录配置，不调用引擎（引擎初始化期间直接设 level/pitch 易崩溃） */
JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeViewLockConfig(JNIEnv *env, jclass clazz,
                                                  jint lock, jfloat level, jfloat pitch) {
    (void) env;
    (void) clazz;
    g_viewLock = lock != 0 ? 1 : 0;
    g_viewLevel = level;
    g_viewPitch = pitch;
    viewLog("viewLockConfig lock=%d level=%.3f pitch=%.3f (defer apply)", g_viewLock,
            g_viewLevel, g_viewPitch);
}

JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeInstLockConfig(JNIEnv *env, jclass clazz,
                                                  jint lock, jfloat level, jfloat pitch) {
    (void) env;
    (void) clazz;
    g_instLock = lock != 0 ? 1 : 0;
    g_instLevel = level;
    g_instPitch = pitch;
    viewLog("instLockConfig lock=%d level=%.3f pitch=%.3f (defer apply)", g_instLock,
            g_instLevel, g_instPitch);
}
/* 兼容旧调用：dump 用不到，保留空实现避免 Java 侧报错 */
JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeViewDump(JNIEnv *env, jclass clazz, jstring path) {
    (void) env;
    (void) clazz;
    (void) path;
    return 0;
}

/* ---------- v250b：主线程 tick（由 Java MAIN Handler 定时调用，单次纠偏） ---------- */
JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeViewTick(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    if (!g_viewLock) {
        return;
    }
    void *mv = viewGetMapViewHandle();
    if (mv == 0 || !viewIsMapView(mv)) {
        return;
    }
    float cur = viewGetLevel(mv);
    float want = viewClampLevel(mv, g_viewLevel);
    if (want >= 0.0f && cur >= 0.0f && fabsf(cur - want) > 0.12f) {
        viewSetLevel(mv, want);
        __sync_add_and_fetch(&g_viewWatchReapplied, 1);
        viewLog("tick main reapply cur=%.2f -> %.2f", cur, want);
    }
    /* v306：俯仰角独立纠偏（地库/3D 切换会只改 pitch 不改 level，不能只在 level 漂移时才设） */
    if (g_viewPitch >= 0.0f) {
        viewSetPitch(mv, viewClampPitch(mv, g_viewPitch));
        if ((++g_viewPitchTicks == 1) || (g_viewPitchTicks % 40) == 0) {
            viewLog("main pitch enforced x%d target=%.1f", g_viewPitchTicks, g_viewPitch);
        }
    }
    if (viewGetDynamicLock(mv) != 1) {
        viewSetDynamicLock(mv, 1);
        viewSetGuideLock(1);
    }
}

JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeInstTick(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    if (!g_instLock) {
        return;
    }
    void *imv = viewFindInstMapView();
    if (imv == 0) {
        return;
    }
    float cur = viewGetLevel(imv);
    float want = viewClampLevel(imv, g_instLevel);
    if (want >= 0.0f && cur >= 0.0f && fabsf(cur - want) > 0.12f) {
        viewSetLevel(imv, want);
        __sync_add_and_fetch(&g_instWatchReapply, 1);
        viewLog("tick inst reapply cur=%.2f -> %.2f", cur, want);
    }
    /* v306：俯仰角独立纠偏（用户反馈：从地库出来 level 没变但 pitch 被改，直到手动重应用才锁住） */
    if (g_instPitch >= 0.0f) {
        viewSetPitch(imv, viewClampPitch(imv, g_instPitch));
        if ((++g_instPitchTicks == 1) || (g_instPitchTicks % 40) == 0) {
            viewLog("inst pitch enforced x%d target=%.1f", g_instPitchTicks, g_instPitch);
        }
    }
    if (viewGetDynamicLock(imv) != 1) {
        viewSetDynamicLock(imv, 1);
    }
}