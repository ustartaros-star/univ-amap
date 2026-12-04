/* ds_navi_signal.c — 导航状态精准信号（v275）
 *
 * 钩 libhsl 导出的导航开始/结束函数，给 Java 提供精确的"导航中/导航结束"事件：
 *   hsl::GuideInfoExport::OnStartNavi(bl::NaviType)     -> NaviSignal.onNativeNavi(1)
 *   hsl::GuideInfoExport::OnEndStopNavi(bl::NaviType)   -> NaviSignal.onNativeNavi(0)
 *
 * 用途：ETA/导航卡/服务区卡 等组件在退出导航时立即隐藏，不再等 7 秒兜底超时。
 * 车道条仍走原有车道硬信号（本身已精准）。
 */
#include <stdint.h>
#include <dlfcn.h>

typedef void (*navi_state_fn)(void *, int);

static JavaVM *g_naviVm = 0;
static jclass g_naviSinkCls = 0;
static jmethodID g_naviSinkMid = 0;
static navi_state_fn g_naviStartTramp = 0;
static navi_state_fn g_naviEndTramp = 0;
static volatile int g_naviInstalled = 0;
static volatile long long g_naviLastEndMs = 0;

static long long naviNowMs(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (long long) t.tv_sec * 1000 + t.tv_nsec / 1000000;
}

static void naviLog(const char *fmt, ...) {
    char buf[220];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    __android_log_print(ANDROID_LOG_WARN, "DshNavi", "%s", buf);
    dshLogWrite("NaviSignal", "%s", buf);
}

static void naviNotifyJava(int state) {
    if (g_naviVm == 0 || g_naviSinkCls == 0 || g_naviSinkMid == 0) {
        return;
    }
    JNIEnv *env = 0;
    jint rc = (*g_naviVm)->GetEnv(g_naviVm, (void **) &env, JNI_VERSION_1_6);
    if (rc != JNI_OK) {
        if ((*g_naviVm)->AttachCurrentThread(g_naviVm, &env, 0) != JNI_OK) {
            return;
        }
    }
    (*env)->CallStaticVoidMethod(env, g_naviSinkCls, g_naviSinkMid, state);
}

static int naviSafePrologue(void *target) {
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

static void *naviSym(const char *name) {
    void *h = dlopen("libhsl.so", RTLD_NOW);
    if (h == 0) {
        naviLog("dlopen libhsl failed");
        return 0;
    }
    void *p = dlsym(h, name);
    if (p == 0) {
        naviLog("dlsym %s failed", name);
    }
    return p;
}

static void naviStartHook(void *thiz, int naviType) {
    dshCrumb("N.naviStart", naviType);
    naviLog("OnStartNavi type=%d", naviType);
    naviNotifyJava(1);
    if (g_naviStartTramp != 0) {
        g_naviStartTramp(thiz, naviType);
    }
}

static void naviEndHook(void *thiz, int naviType) {
    long long now = naviNowMs();
    /* 去重：同一时刻可能多处回调；500ms 内只通知一次 Java */
    if (now - g_naviLastEndMs > 500) {
        g_naviLastEndMs = now;
        dshCrumb("N.naviEnd", naviType);
        naviLog("OnEndStopNavi type=%d", naviType);
        naviNotifyJava(0);
    }
    if (g_naviEndTramp != 0) {
        g_naviEndTramp(thiz, naviType);
    }
}

JNIEXPORT jboolean JNICALL
Java_com_dsheta_NativeBridge_nativeInstallNaviSignal(JNIEnv *env, jclass clazz, jclass sink) {
    (void) clazz;
    if (g_naviInstalled) {
        return JNI_TRUE;
    }
    if (env != 0 && sink != 0) {
        (*env)->GetJavaVM(env, &g_naviVm);
        if (g_naviSinkCls != 0) {
            (*env)->DeleteGlobalRef(env, g_naviSinkCls);
        }
        g_naviSinkCls = (*env)->NewGlobalRef(env, sink);
        g_naviSinkMid = (*env)->GetStaticMethodID(env, sink, "onNativeNavi", "(I)V");
        if (g_naviSinkMid == 0) {
            naviLog("install: onNativeNavi(I)V not found");
            return JNI_FALSE;
        }
    }
    int ok = 0;
    void *start = naviSym("_ZN3hsl15GuideInfoExport11OnStartNaviEN2bl8NaviTypeE");
    if (start != 0 && naviSafePrologue(start)) {
        if (laneHookPatch(start, (void *) naviStartHook, "NaviSignal.OnStartNavi")) {
            g_naviStartTramp = (navi_state_fn) g_laneHooks[g_laneHookCount - 1].tramp;
            ok++;
        } else {
            naviLog("patch OnStartNavi failed");
        }
    } else if (start != 0) {
        naviLog("OnStartNavi prologue unsafe, skip");
    }
    void *end = naviSym("_ZN3hsl15GuideInfoExport13OnEndStopNaviEN2bl8NaviTypeE");
    if (end != 0 && naviSafePrologue(end)) {
        if (laneHookPatch(end, (void *) naviEndHook, "NaviSignal.OnEndStopNavi")) {
            g_naviEndTramp = (navi_state_fn) g_laneHooks[g_laneHookCount - 1].tramp;
            ok++;
        } else {
            naviLog("patch OnEndStopNavi failed");
        }
    } else if (end != 0) {
        naviLog("OnEndStopNavi prologue unsafe, skip");
    }
    g_naviInstalled = ok;
    naviLog("installNaviSignal ok=%d", ok);
    return ok >= 1 ? JNI_TRUE : JNI_FALSE;
}
