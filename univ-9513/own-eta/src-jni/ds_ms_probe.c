/* ds_ms_probe.c — 仪表"全程路况条/进度条"探针（v275）
 *
 * 目的：定位副屏（仪表，engine id 由 MultiScreenService 映射）全屏导航时，
 *       全程路况条/进度条是否创建、高度是否被设为 0、是否被 SetAllowShow(false) 隐藏。
 *
 * 钩的导出函数（libhsl / libCommon / libGFrame，均从 /system/lib64 加载）：
 *   hsl::MultiScreenService::SetCrossViewProgressBarHeight(bl::MapEngineID,int)
 *   CGCustomCruiseTrafficLaneView::SetAllowShow(bool)
 *   CGCustomCruiseTrafficLaneView::showNaviLaneInfo(bl::LaneInfo const&, int)
 *   CGCustomCruiseTrafficLaneView::showCruiseLaneInfo(bl::LaneInfo const&, int)
 *   GNS_FRAME::CGProgressBar::setProgress(int)
 *
 * 日志 tag = MS；同时进 logcat 与 nvalogs。
 * 强制调试（不改默认行为）：nativeMsForce(height, show)
 *   height>0 时把 SetCrossViewProgressBarHeight 的高度强制为 height；
 *   show=1 时把 SetAllowShow 强制为 true。
 */
#include <stdint.h>
#include <dlfcn.h>

typedef void (*ms_set_height_fn)(void *, int, int);
typedef void *(*ms_get_instance_fn)(void);
typedef void (*ms_cross_param_fn)(void *, int, const void *);
typedef void (*ms_allow_show_fn)(void *, int);
typedef void (*ms_show_lane_fn)(void *, void *, int);
typedef void (*ms_set_progress_fn)(void *, int);

static ms_set_height_fn g_msSetHeightTramp = 0;
static ms_get_instance_fn g_msGetInstance = 0;
static ms_cross_param_fn g_msCrossParamTramp = 0;
static volatile int g_msCrossParamCalls = 0;
static volatile int g_msLastParam[16];
static volatile int g_msLastEngine = -1;
static volatile int g_msHaveParam = 0;
static ms_allow_show_fn g_msAllowShowTramp = 0;
static ms_show_lane_fn g_msShowNaviTramp = 0;
static ms_show_lane_fn g_msShowCruiseTramp = 0;
static ms_set_progress_fn g_msSetProgressTramp = 0;

static volatile int g_msForceHeight = 0;   /* >0: 强制高度 */
static volatile int g_msForceShow = 0;     /* 1: 强制允许显示 */
static volatile int g_msProbeInstalled = 0;
static volatile int g_msSetHeightCalls = 0;
static volatile int g_msAllowCalls = 0;
static volatile int g_msShowNaviCalls = 0;
static volatile int g_msShowCruiseCalls = 0;
static volatile int g_msProgressCalls = 0;
static volatile long g_msLastLogMs = 0;

static long long msNowMs(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (long long) t.tv_sec * 1000 + t.tv_nsec / 1000000;
}

static void msLog(const char *fmt, ...) {
    char buf[256];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    __android_log_print(ANDROID_LOG_WARN, "MS", "%s", buf);
    dshLogWrite("MS", "%s", buf);
}

/* 首 4 条指令含 PC 相关则不安全（trampoline 不重定位） */
static int msSafePrologue(void *target) {
    if (target == 0) {
        return 0;
    }
    uint32_t *p = (uint32_t *) target;
    for (int k = 0; k < 4; k++) {
        uint32_t w = p[k];
        if ((w & 0x7C000000u) == 0x14000000u) return 0; /* B/BL */
        if ((w & 0x1F000000u) == 0x10000000u) return 0; /* ADR/ADRP */
        if ((w & 0x7E000000u) == 0x34000000u) return 0; /* CBZ/CBNZ */
        if ((w & 0x7E000000u) == 0x36000000u) return 0; /* TBZ/TBNZ */
        if ((w & 0x3B000000u) == 0x18000000u) return 0; /* LDR literal */
    }
    return 1;
}

static void *msDlsym(const char *lib, const char *sym) {
    void *h = dlopen(lib, RTLD_NOW);
    if (h == 0) {
        msLog("dlopen %s failed: %s", lib, dlerror());
        return 0;
    }
    void *p = dlsym(h, sym);
    if (p == 0) {
        msLog("dlsym %s failed", sym);
    }
    return p;
}

static void msCrossParamHook(void *thiz, int engineId, const void *param) {
    g_msCrossParamCalls++;
    const int *p = (const int *) param;
    if (p != 0) {
        for (int i = 0; i < 16; i++) {
            g_msLastParam[i] = p[i];
        }
        g_msLastEngine = engineId;
        g_msHaveParam = 1;
        msLog("SetCrossViewParam engine=%d [%d,%d,%d,%d,%d,%d,%d,%d,%d,%d]", engineId,
              p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7], p[8], p[9]);
    } else {
        msLog("SetCrossViewParam engine=%d param=null", engineId);
    }
    if (g_msCrossParamTramp != 0) {
        g_msCrossParamTramp(thiz, engineId, param);
    }
}

static void msSetHeightHook(void *thiz, int engineId, int height) {
    g_msSetHeightCalls++;
    int h = height;
    if (g_msForceHeight > 0) {
        h = g_msForceHeight;
    }
    long long now = msNowMs();
    if (now - g_msLastLogMs > 500) {
        g_msLastLogMs = now;
        msLog("SetCrossViewProgressBarHeight engine=%d height=%d%s", engineId, height,
              g_msForceHeight > 0 ? " (forced)" : "");
    }
    if (g_msSetHeightTramp != 0) {
        g_msSetHeightTramp(thiz, engineId, h);
    }
}

static void msAllowShowHook(void *thiz, int allow) {
    g_msAllowCalls++;
    int a = allow;
    if (g_msForceShow) {
        a = 1;
    }
    msLog("SetAllowShow allow=%d%s", allow, g_msForceShow ? " (forced)" : "");
    if (g_msAllowShowTramp != 0) {
        g_msAllowShowTramp(thiz, a);
    }
}

static void msShowNaviHook(void *thiz, void *laneInfo, int flag) {
    g_msShowNaviCalls++;
    long long now = msNowMs();
    if (now - g_msLastLogMs > 1000) {
        g_msLastLogMs = now;
        msLog("showNaviLaneInfo info=%p flag=%d", laneInfo, flag);
    }
    if (g_msShowNaviTramp != 0) {
        g_msShowNaviTramp(thiz, laneInfo, flag);
    }
}

static void msShowCruiseHook(void *thiz, void *laneInfo, int flag) {
    g_msShowCruiseCalls++;
    long long now = msNowMs();
    if (now - g_msLastLogMs > 1000) {
        g_msLastLogMs = now;
        msLog("showCruiseLaneInfo info=%p flag=%d", laneInfo, flag);
    }
    if (g_msShowCruiseTramp != 0) {
        g_msShowCruiseTramp(thiz, laneInfo, flag);
    }
}

static void msSetProgressHook(void *thiz, int progress) {
    static int last = -99999;
    g_msProgressCalls++;
    if (progress != last) {
        last = progress;
        msLog("CGProgressBar setProgress=%d", progress);
    }
    if (g_msSetProgressTramp != 0) {
        g_msSetProgressTramp(thiz, progress);
    }
}

#define MS_TRY_HOOK(lib, sym, hook, trampVar, name) \
    do { \
        void *p = msDlsym(lib, sym); \
        if (p != 0 && msSafePrologue(p)) { \
            if (laneHookPatch(p, (void *) (hook), name)) { \
                trampVar = (void *) g_laneHooks[g_laneHookCount - 1].tramp; \
                msLog("hook ok: %s", name); \
                ok++; \
            } else { \
                msLog("hook failed: %s", name); \
            } \
        } else if (p != 0) { \
            msLog("hook skip (unsafe prologue): %s", name); \
        } \
    } while (0)

static void msReadForceFile(void) {
    FILE *f = fopen("/sdcard/ms_force.cfg", "r");
    if (f == 0) {
        return;
    }
    int h = 0, show = 0;
    if (fscanf(f, "%d %d", &h, &show) == 2) {
        g_msForceHeight = h > 0 ? h : 0;
        g_msForceShow = show > 0 ? 1 : 0;
        msLog("force file: height=%d show=%d", g_msForceHeight, g_msForceShow);
    }
    fclose(f);
}
/* ---- 仪表 CrossView（右侧"现在/剩余全程"卡片+路况条）可见性探针 ---- */
typedef void (*ms_show_cv_fn)(void *, int, int);
static ms_show_cv_fn g_msShowCvTramp = 0;
static volatile int g_msCvInstalled = 0;
static volatile int g_msCvCalls = 0;
static volatile int g_msCvForce = 0;
static volatile int g_msCvType = 7;

static void msShowCrossViewHook(void *thiz, int visible, int type) {
    g_msCvCalls++;
    msLog("ShowCrossView visible=%d type=%d%s", visible, type,
          g_msCvForce ? " (forced)" : "");
    int v = visible;
    int ty = type;
    if (g_msCvForce) {
        v = 1;
        ty = g_msCvType;
    }
    if (g_msShowCvTramp != 0) {
        g_msShowCvTramp(thiz, v, ty);
    }
}

static int msInstallCrossViewHook(void) {
    if (g_msCvInstalled) {
        return g_msCvInstalled;
    }
    uintptr_t base = libBase("libInstrumentPannelLarge.so");
    if (base == 0) {
        msLog("crossview: libInstrumentPannelLarge not loaded yet");
        return 0;
    }
    void *f = (void *) (base + 0x2b924UL);   /* AutoNavi2dCrossView::ShowCrossView(bool, bl::CrossType) */
    if (!msSafePrologue(f)) {
        msLog("crossview: unsafe prologue");
        return 0;
    }
    if (laneHookPatch(f, (void *) msShowCrossViewHook, "MS.ShowCrossView")) {
        g_msShowCvTramp = (ms_show_cv_fn) g_laneHooks[g_laneHookCount - 1].tramp;
        g_msCvInstalled = 1;
        msLog("crossview hook ok");
    }
    return g_msCvInstalled;
}

JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeMsCrossViewForce(JNIEnv *env, jclass clazz, jint on, jint type) {
    (void) env;
    (void) clazz;
    g_msCvForce = on > 0 ? 1 : 0;
    if (type > 0) {
        g_msCvType = type;
    }
    msInstallCrossViewHook();
    msLog("crossview force=%d type=%d installed=%d", g_msCvForce, g_msCvType, g_msCvInstalled);
}
JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeInstallMsProbe(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    if (g_msProbeInstalled) {
        return g_msProbeInstalled;
    }
    int ok = 0;
    msReadForceFile();
    {
        void *p = msDlsym("libhsl.so", "_ZN3hsl18MultiScreenService11GetInstanceEv");
        if (p != 0) {
            g_msGetInstance = (ms_get_instance_fn) p;
            msLog("resolved GetInstance");
        }
    }
    MS_TRY_HOOK("libhsl.so",
                "_ZN3hsl18MultiScreenService29SetCrossViewProgressBarHeightEN2bl11MapEngineIDEi",
                msSetHeightHook, g_msSetHeightTramp, "MS.SetCrossViewProgressBarHeight");
    MS_TRY_HOOK("libCommon.so",
                "_ZN29CGCustomCruiseTrafficLaneView12SetAllowShowEb",
                msAllowShowHook, g_msAllowShowTramp, "MS.CruiseTrafficLane.SetAllowShow");
    MS_TRY_HOOK("libCommon.so",
                "_ZN29CGCustomCruiseTrafficLaneView16showNaviLaneInfoERKN2bl8LaneInfoEi",
                msShowNaviHook, g_msShowNaviTramp, "MS.CruiseTrafficLane.showNavi");
    MS_TRY_HOOK("libCommon.so",
                "_ZN29CGCustomCruiseTrafficLaneView18showCruiseLaneInfoERKN2bl8LaneInfoEi",
                msShowCruiseHook, g_msShowCruiseTramp, "MS.CruiseTrafficLane.showCruise");
    MS_TRY_HOOK("libhsl.so",
                "_ZN3hsl18MultiScreenService17SetCrossViewParamEN2bl11MapEngineIDERKNS_14CrossViewParamE",
                msCrossParamHook, g_msCrossParamTramp, "MS.SetCrossViewParam");
    MS_TRY_HOOK("libGFrame.so",
                "_ZN9GNS_FRAME13CGProgressBar11setProgressEi",
                msSetProgressHook, g_msSetProgressTramp, "MS.CGProgressBar.setProgress");
    g_msProbeInstalled = ok;
    msLog("installMsProbe ok=%d", ok);
    return ok;
}
JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeMsStats(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    msLog("stats installed=%d setHeight=%d allow=%d showNavi=%d showCruise=%d progress=%d "
          "forceH=%d forceShow=%d", g_msProbeInstalled, g_msSetHeightCalls, g_msAllowCalls,
          g_msShowNaviCalls, g_msShowCruiseCalls, g_msProgressCalls, g_msCrossParamCalls, g_msCvCalls,
          g_msForceHeight, g_msForceShow);
}

JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeMsApplyMode2(JNIEnv *env, jclass clazz, jint engine,
                                               jint x, jint y, jint w, jint h) {
    (void) env;
    (void) clazz;
    if (g_msCrossParamTramp == 0 || g_msGetInstance == 0) {
        msLog("applyMode2 unavailable (tramp=%p gi=%p)", g_msCrossParamTramp, g_msGetInstance);
        return;
    }
    void *inst = g_msGetInstance();
    if (inst == 0) {
        msLog("applyMode2: GetInstance null");
        return;
    }
    int param[16];
    if (g_msHaveParam) {
        for (int i = 0; i < 16; i++) {
            param[i] = g_msLastParam[i];
        }
    } else {
        for (int i = 0; i < 16; i++) {
            param[i] = 0;
        }
    }
    param[0] = x;
    param[1] = y;
    param[2] = w;
    param[3] = h;
    int eng = engine > 0 ? engine : (g_msLastEngine > 0 ? g_msLastEngine : 5);
    msLog("applyMode2 engine=%d rect=[%d,%d,%d,%d] base=[%d,%d,%d,%d]", eng, x, y, w, h,
          param[4], param[5], param[6], param[7]);
    g_msCrossParamTramp(inst, eng, param);
}
JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeMsApplyHeight(JNIEnv *env, jclass clazz, jint engine, jint height) {
    (void) env;
    (void) clazz;
    if (g_msSetHeightTramp == 0 || g_msGetInstance == 0) {
        msLog("applyHeight unavailable (hook=%p gi=%p)", g_msSetHeightTramp, g_msGetInstance);
        return;
    }
    void *inst = g_msGetInstance();
    if (inst == 0) {
        msLog("applyHeight: GetInstance null");
        return;
    }
    msLog("applyHeight engine=%d height=%d", engine, height);
    g_msSetHeightTramp(inst, engine, height);
}

JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeMsForce(JNIEnv *env, jclass clazz, jint height, jint show) {
    (void) env;
    (void) clazz;
    g_msForceHeight = height > 0 ? height : 0;
    g_msForceShow = show > 0 ? 1 : 0;
    msLog("force height=%d show=%d", g_msForceHeight, g_msForceShow);
}
