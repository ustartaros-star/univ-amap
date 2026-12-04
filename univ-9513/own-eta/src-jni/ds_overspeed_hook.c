/* ds_overspeed_hook.c — 主屏"超速红边呼吸光"硬信号（v260）
 *
 * 目标：副屏红边必须与主屏**实际显示**完全一致（历史问题：主屏不红副屏红）。
 * 因此直接钩"主屏红边最终显示/隐藏"的那一层——HMI Scene 的 setVisibleFullScreenOverSpeed：
 *
 *  scene 层（libCommon.so）：
 *    scene::CGSceneNaviSpeed::setVisibleFullScreenOverSpeed(bool)            0xe10534
 *    scene::CGSceneNaviSpeed3D::setVisibleFullScreenOverSpeed(bool)          0xe585dc
 *    scene::CGSceneSimpleNaviSpeed::setVisibleFullScreenOverSpeed(bool)      0xe6110c
 *    scene::CGSceneNaviSpeedCruise::setVisibleFullScreenOverSpeed(bool)      0xd1d860
 *    scene::CGSceneUICmptCruise::setVisibleFullScreenOverSpeed(bool)         0xcb4068
 *  HMI 层（libautonavi.so，scene 不可用时兜底）：
 *    hmi::CNaviSpeedComponent::SetFullScreenOverSpeedHMI(bool)               0x786ff4
 *    hmi::CCruiseNaviSpeedComponent::UpdateFullOverSpeed(bool)               0xa7aa18
 *    hmi::CTBTComponent/CGGuideInfoComponent::SetFullScreenOverSpeedHMI(bool) 0x77be60
 *  guide 层（libhsl.so）：
 *    hsl::GuideOperationImpl::SetFullScreenOverSpeed(bool)                   0x9d8cb4（调试注入用）
 *    hsl::GuideOperationImpl::UpdateLimitCameraOverSpeed(type)               0x9d859c（红边浓度 10%/20%）
 *
 * 回调 Java：OverspeedSignal.onNativeOverspeed(kind, value, src)
 *   kind=2 scene 可见性（src=0..4）
 *   kind=3 HMI 可见性（src=0..2）
 *   kind=4 guide fullScreen bool
 *   kind=1 camera over speed type（0/1/2）
 */
#include <stdint.h>

typedef struct {
    const char *lib;
    uintptr_t off;
    const char *name;
    int kind;
    int src;
    void *tramp;
} OvsTarget;

static OvsTarget g_ovsTargets[] = {
        {"libCommon.so",    0xe10534UL, "SceneNaviSpeed",        2, 0, 0},
        {"libCommon.so",    0xe585dcUL, "SceneNaviSpeed3D",      2, 1, 0},
        {"libCommon.so",    0xe6110cUL, "SceneSimpleNaviSpeed",  2, 2, 0},
        {"libCommon.so",    0xd1d860UL, "SceneNaviSpeedCruise",  2, 3, 0},
        {"libCommon.so",    0xcb4068UL, "SceneUICmptCruise",     2, 4, 0},
        {"libautonavi.so",  0x786ff4UL, "HmiNaviSpeed",          3, 0, 0},
        {"libautonavi.so",  0xa7aa18UL, "HmiCruiseNaviSpeed",    3, 1, 0},
        {"libautonavi.so",  0x77be60UL, "HmiTbt/GuideInfo",      3, 2, 0},
        {"libautonavi.so",  0x77b990UL, "HmiGuideInfoFullScreen", 3, 3, 0},   /* v264：巡航/引导信息全屏超速（此前遗漏） */
        {"libhsl.so",       0x9d8cb4UL, "GuideFullScreen",       4, 0, 0},
        {"libhsl.so",       0x9d859cUL, "GuideLimitCameraType",  1, 0, 0},
        {"libautonavi.so",  0xa84724UL, "CruiseFragmentLimitCam", 5, 0, 0},
        {"libautonavi.so",  0x6b06dcUL, "CruiseNaviSpeedLimitCam", 5, 1, 0},
};

#define OVS_TARGET_COUNT ((int) (sizeof(g_ovsTargets) / sizeof(g_ovsTargets[0])))

static volatile int g_ovsInstalled = 0;
static volatile int g_ovsSceneCount = 0;   /* scene 层已安装数量 */
static volatile int g_ovsHmiCount = 0;
static volatile int g_ovsForce = -1;       /* -1=正常；0/1=调试强制 guide 的 bool */
static volatile int g_ovsSceneVis[8];
static volatile int g_ovsHmiVis[8];
static volatile int g_ovsGuideFull = 0;
static volatile int g_ovsCamType = 0;
static volatile int g_ovsCalls = 0;

static JavaVM *g_ovsVm = 0;
static jclass g_ovsSinkCls = 0;
static jmethodID g_ovsSinkMid = 0;

static void ovsLog(const char *fmt, ...) {
    char buf[256];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    __android_log_print(ANDROID_LOG_WARN, "DshOvs", "%s", buf);
    dshLogWrite("Ovs", "%s", buf);
}

static void ovsNotifyJava(int kind, int value, int src) {
    if (g_ovsVm == 0 || g_ovsSinkCls == 0 || g_ovsSinkMid == 0) {
        return;
    }
    JNIEnv *env = 0;
    jint rc = (*g_ovsVm)->GetEnv(g_ovsVm, (void **) &env, JNI_VERSION_1_6);
    if (rc != JNI_OK) {
        if ((*g_ovsVm)->AttachCurrentThread(g_ovsVm, &env, 0) != JNI_OK) {
            return;
        }
    }
    (*env)->CallStaticVoidMethod(env, g_ovsSinkCls, g_ovsSinkMid, kind, value, src);
}

/* 通用 (this, bool) 钩子：全部 scene/HMI/guide-fullscreen 都是这个签名 */
static void ovsBoolHookCommon(void *thiz, int value, int idx) {
    OvsTarget *t = &g_ovsTargets[idx];
    __sync_add_and_fetch(&g_ovsCalls, 1);
    int v = value & 1;
    if (t->kind == 4) {
        if (g_ovsForce >= 0) {
            v = g_ovsForce;
            value = v;
        }
        if (g_ovsGuideFull == v) {
            goto call_orig;
        }
        g_ovsGuideFull = v;
    } else if (t->kind == 2) {
        if (g_ovsSceneVis[t->src] == v) {
            goto call_orig;
        }
        g_ovsSceneVis[t->src] = v;
    } else if (t->kind == 3) {
        if (g_ovsHmiVis[t->src] == v) {
            goto call_orig;
        }
        g_ovsHmiVis[t->src] = v;
    }
    dshCrumb("N.ovsBool", (t->kind << 4) | v);
    ovsLog("%s -> %d", t->name, v);
    ovsNotifyJava(t->kind, v, t->src);
call_orig:
    if (t->tramp != 0) {
        ((void (*)(void *, int)) t->tramp)(thiz, value);
    }
}

static void ovsHook0(void *a, int b) { ovsBoolHookCommon(a, b, 0); }
static void ovsHook1(void *a, int b) { ovsBoolHookCommon(a, b, 1); }
static void ovsHook2(void *a, int b) { ovsBoolHookCommon(a, b, 2); }
static void ovsHook3(void *a, int b) { ovsBoolHookCommon(a, b, 3); }
static void ovsHook4(void *a, int b) { ovsBoolHookCommon(a, b, 4); }
static void ovsHook5(void *a, int b) { ovsBoolHookCommon(a, b, 5); }
static void ovsHook6(void *a, int b) { ovsBoolHookCommon(a, b, 6); }
static void ovsHook7(void *a, int b) { ovsBoolHookCommon(a, b, 7); }
static void ovsHook8(void *a, int b) { ovsBoolHookCommon(a, b, 8); }

/* kind=1：UpdateLimitCameraOverSpeed(NaviCameraOverSpeedType) —— 参数枚举(int) */
static void ovsHookCamType(void *thiz, int type) {
    OvsTarget *t = &g_ovsTargets[9];
    int changed = (g_ovsCamType != type);
    g_ovsCamType = type;
    if (changed) {
        ovsLog("cameraOverSpeedType=%d", type);
        ovsNotifyJava(1, type, 0);
    }
    if (t->tramp != 0) {
        ((void (*)(void *, int)) t->tramp)(thiz, type);
    }
}

/* 通用 int 参数钩子（kind=4 走 bool；kind=1 是 cameraType；其余 kind=5 仅记录/调试） */
static volatile int g_ovsIntLast[OVS_TARGET_COUNT + 4];

static void ovsIntHookCommon(void *thiz, int v, int idx) {
    OvsTarget *t = &g_ovsTargets[idx];
    if (t->kind == 4) {
        ovsBoolHookCommon(thiz, v, idx);
        return;
    }
    /* v272：只在值变化时打日志/回调，避免高频轮询刷日志 */
    int changed = (idx >= 0 && idx < (int) (sizeof(g_ovsIntLast) / sizeof(g_ovsIntLast[0])))
                  ? (g_ovsIntLast[idx] != v) : 1;
    if (changed) {
        if (idx >= 0 && idx < (int) (sizeof(g_ovsIntLast) / sizeof(g_ovsIntLast[0]))) {
            g_ovsIntLast[idx] = v;
        }
        ovsLog("%s arg=%d", t->name, v);
        dshLogWrite("Ovs", "%s arg=%d", t->name, v);
        if (t->kind == 1) {
            g_ovsCamType = v;
            ovsNotifyJava(1, v, 0);
        } else {
            ovsNotifyJava(5, v, t->src);
        }
    }
    if (t->tramp != 0) {
        ((void (*)(void *, int)) t->tramp)(thiz, v);
    }
}
static void ovsB0(void *a,int b){ ovsBoolHookCommon(a,b,0); }
static void ovsB1(void *a,int b){ ovsBoolHookCommon(a,b,1); }
static void ovsB2(void *a,int b){ ovsBoolHookCommon(a,b,2); }
static void ovsB3(void *a,int b){ ovsBoolHookCommon(a,b,3); }
static void ovsB4(void *a,int b){ ovsBoolHookCommon(a,b,4); }
static void ovsB5(void *a,int b){ ovsBoolHookCommon(a,b,5); }
static void ovsB6(void *a,int b){ ovsBoolHookCommon(a,b,6); }
static void ovsB7(void *a,int b){ ovsBoolHookCommon(a,b,7); }
static void ovsB8(void *a,int b){ ovsBoolHookCommon(a,b,8); }
static void ovsB9(void *a,int b){ ovsBoolHookCommon(a,b,9); }
static void ovsI10(void *a,int b){ ovsIntHookCommon(a,b,10); }
static void ovsI11(void *a,int b){ ovsIntHookCommon(a,b,11); }
static void ovsI12(void *a,int b){ ovsIntHookCommon(a,b,12); }

static void *ovsHooks[OVS_TARGET_COUNT] = {
        (void *) ovsB0, (void *) ovsB1, (void *) ovsB2, (void *) ovsB3, (void *) ovsB4,
        (void *) ovsB5, (void *) ovsB6, (void *) ovsB7, (void *) ovsB8, (void *) ovsB9,
        (void *) ovsI10, (void *) ovsI11, (void *) ovsI12,
};
JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeInstallOverspeedHooks(JNIEnv *env, jclass clazz,
                                                         jclass sink) {
    (void) clazz;
    if (g_ovsInstalled) {
        return g_ovsInstalled;
    }
    if (env != 0 && sink != 0) {
        (*env)->GetJavaVM(env, &g_ovsVm);
        if (g_ovsSinkCls != 0) {
            (*env)->DeleteGlobalRef(env, g_ovsSinkCls);
        }
        g_ovsSinkCls = (*env)->NewGlobalRef(env, sink);
        g_ovsSinkMid = (*env)->GetStaticMethodID(env, sink, "onNativeOverspeed", "(III)V");
        if (g_ovsSinkMid == 0) {
            ovsLog("install: method onNativeOverspeed(III)V not found");
            return 0;
        }
    }
    int ok = 0;
    for (int i = 0; i < OVS_TARGET_COUNT; i++) {
        OvsTarget *t = &g_ovsTargets[i];
        uintptr_t base = libBase(t->lib);
        if (base == 0) {
            ovsLog("install: %s base not found", t->lib);
            continue;
        }
        void *target = (void *) (base + t->off);
        /* 首 4 条指令确认不含 PC 相关指令才可安全 inline hook（均为 stp/sub/str 等） */
        uint32_t *p = (uint32_t *) target;
        int safe = 1;
        for (int k = 0; k < 4; k++) {
            uint32_t w = p[k];
            uint32_t top = w & 0x1F000000u;
            /* B/BL/CBZ/TBZ/ADRP/ADR/LDR-literal 等 PC 相关：粗暴过滤 */
            if ((w & 0x7C000000u) == 0x14000000u) safe = 0;          /* B/BL */
            if ((w & 0x1F000000u) == 0x10000000u) safe = 0;          /* ADR/ADRP */
            if ((w & 0x7E000000u) == 0x34000000u) safe = 0;          /* CBZ/CBNZ */
            if ((w & 0x7E000000u) == 0x36000000u) safe = 0;          /* TBZ/TBNZ */
            if ((w & 0x3B000000u) == 0x18000000u) safe = 0;          /* LDR literal */
            (void) top;
        }
        if (!safe) {
            ovsLog("install: %s @%p has PC-rel in first 4 insns, skip", t->name, target);
            continue;
        }
        if (laneHookPatch(target, ovsHooks[i], t->name)) {
            t->tramp = g_laneHooks[g_laneHookCount - 1].tramp;
            ok++;
            if (t->kind == 2) {
                g_ovsSceneCount++;
            } else if (t->kind == 3) {
                g_ovsHmiCount++;
            }
        } else {
            ovsLog("install: patch %s failed", t->name);
        }
    }
    g_ovsInstalled = ok;
    ovsLog("installOverspeedHooks ok=%d/%d scene=%d hmi=%d", ok, OVS_TARGET_COUNT,
           g_ovsSceneCount, g_ovsHmiCount);
    dshLogWrite("Ovs", "installOverspeedHooks ok=%d/%d scene=%d hmi=%d", ok,
                OVS_TARGET_COUNT, g_ovsSceneCount, g_ovsHmiCount);
    return ok;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeOverspeedState(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    int sceneVis = 0;
    for (int i = 0; i < 8; i++) {
        if (g_ovsSceneVis[i]) {
            sceneVis = 1;
            break;
        }
    }
    return (sceneVis & 1) | ((g_ovsCamType & 7) << 1) | ((g_ovsGuideFull & 1) << 4)
            | ((g_ovsSceneCount & 0xf) << 5) | ((g_ovsHmiCount & 0xf) << 9);
}

JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeOverspeedStats(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    ovsLog("stats: installed=%d scene=%d hmi=%d guideFull=%d camType=%d calls=%d "
           "sceneVis=%d%d%d%d%d hmiVis=%d%d%d force=%d",
           g_ovsInstalled, g_ovsSceneCount, g_ovsHmiCount, g_ovsGuideFull, g_ovsCamType,
           g_ovsCalls, g_ovsSceneVis[0], g_ovsSceneVis[1], g_ovsSceneVis[2],
           g_ovsSceneVis[3], g_ovsSceneVis[4], g_ovsHmiVis[0], g_ovsHmiVis[1],
           g_ovsHmiVis[2], g_ovsForce);
}

JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeOverspeedInject(JNIEnv *env, jclass clazz,
                                                   jint force, jint unused) {
    (void) env;
    (void) clazz;
    (void) unused;
    g_ovsForce = force > 0 ? 1 : 0;
    ovsLog("inject force=%d", g_ovsForce);
    dshLogWrite("Ovs", "inject force=%d", g_ovsForce);
}
