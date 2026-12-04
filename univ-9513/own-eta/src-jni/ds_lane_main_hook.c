/* ds_lane_main_hook.c �?主屏"车道指引"硬信号（2026-12-02�? *
 * 目标进程：com.autonavi.amapauto（飞屏包 9.5.0.600013�? * 模块：libautonavi.so / libhsl.so
 *
 * 已逆向确认的显�?隐藏链路（libautonavi，主�?native HMI）：
 *   导航: hmi::CGGuideInfoComponent::OnShowNaviLaneInfoHMI()   0x775724
 *         hmi::CGGuideInfoComponent::OnHideNaviLaneInfoHMI()   0x77af4c
 *         -> hmi::CLaneInfoComponent::ShowNaviLaneInfo()       0x7710cc
 *         -> hmi::CLaneInfoComponent::HideLaneInfo()           0x770f4c
 *         -> hmi::CLaneInfoComponent::UpdateVisible()          0x7733d0
 *            计算 visible = allowShow[+0x380] && hasLane[+0x381]
 *            （view=[+0x258]，forceHide1=[+0x388]，forceHide2=[+0x390]�? *            然后 tail-call hmi::OnTrafficLaneVisibleChanged(bool) 0x774618  <== 硬信�? *   巡航: hmi::CCruiseLaneInfoComponent::UpdateVisible()       0x6de860
 *            visible = allowShow[+0x378] && hasLane[+0x379]
 *            （view=[+0x250]，forceHide1=[+0x380]，forceHide2=[+0x388]�? *         入口: hmi::GFragmentCruise::OnShowCruiseLaneInfo()    0xa824b8
 *               hmi::GFragmentCruise::OnHideCruiseLaneInfo()    0xa82670
 *
 * 数据源（libhsl，用于内容解析）�? *   hsl::GuideInfoExport::OnNotifyLaneInfo(ENDataReceiver_, ENaviActiveType_,
 *                                          const bl::LaneInfo&, const bl::TollGateInfo&)
 *                                                              0xa0ea40
 *
 * 所有钩子只�?转发，不改行为；状态变化通过 JNI 回调 LaneSignal.onNativeMainLane(kind,a,b)�? */

#include <stdarg.h>

#define LANE_NAVI_VIS_CHANGED    0x774618UL
#define LANE_NAVI_UV             0x7733d0UL
#define LANE_NAVI_SHOW_HMI       0x775724UL
#define LANE_NAVI_HIDE_HMI       0x77af4cUL
#define LANE_NAVI_SHOW           0x7710ccUL
#define LANE_NAVI_HIDE           0x770f4cUL
#define LANE_CRUISE_UV           0x6de860UL
#define LANE_CRUISE_SHOW_HMI     0xa824b8UL
#define LANE_CRUISE_HIDE_HMI     0xa82670UL
#define LANE_CRUISE_SHOW         0x6dc664UL
#define LANE_CRUISE_HIDE         0x6dc328UL
#define LANE_HSL_NOTIFY          0xa0ea40UL
/* v296 试验：CrossView 进度条（仪表全程路况细条）高度 */
#define MS_CV_PROGRESS_HEIGHT     0xc98324UL
#define MS_GET_INSTANCE           0xc96cbcUL

#define LANE_HOOK_MAX 40

typedef struct LaneHookSlot {
    void *target;
    void *tramp;
    const char *name;
    volatile int calls;
} LaneHookSlot;

static LaneHookSlot g_laneHooks[LANE_HOOK_MAX];
static int g_laneHookCount = 0;
static volatile int g_laneHookInstalled = 0;

static JavaVM *g_laneVm = 0;
static jclass g_laneSinkCls = 0;
static jmethodID g_laneSinkMid = 0;

static volatile int g_naviVis = -1;
static volatile int g_cruiseVis = -1;
static volatile int g_naviVisEvents = 0;
static volatile int g_cruiseVisEvents = 0;
static volatile int g_lastNaviAllow = -1;
static volatile int g_lastNaviHas = -1;
static volatile int g_lastNaviForce = -1;

static volatile int g_cVis = 0, g_cNaviUv = 0, g_cNaviShowHmi = 0, g_cNaviHideHmi = 0;
static volatile int g_cNaviShow = 0, g_cNaviHide = 0, g_cCruiseUv = 0;
static volatile int g_cCruiseShowHmi = 0, g_cCruiseHideHmi = 0;
static volatile int g_cCruiseShow = 0, g_cCruiseHide = 0, g_cHslNotify = 0;

static void laneLog(const char *fmt, ...) {
    char buf[256];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    __android_log_print(ANDROID_LOG_WARN, "DshLane", "%s", buf);
    dshLogWrite("Lane", "%s", buf);
}

static void laneNotifyJava(int kind, int a, int b) {
    if (g_laneVm == 0 || g_laneSinkCls == 0 || g_laneSinkMid == 0) {
        return;
    }
    JNIEnv *env = 0;
    jint rc = (*g_laneVm)->GetEnv(g_laneVm, (void **) &env, JNI_VERSION_1_6);
    if (rc != JNI_OK) {
        if ((*g_laneVm)->AttachCurrentThread(g_laneVm, &env, 0) != JNI_OK) {
            return;
        }
    }
    (*env)->CallStaticVoidMethod(env, g_laneSinkCls, g_laneSinkMid, kind, a, b);
}

static int laneHookPatch(void *target, void *hook, const char *name) {
    if (target == 0 || hook == 0 || g_laneHookCount >= LANE_HOOK_MAX) {
        return 0;
    }
    long page = sysconf(_SC_PAGESIZE);
    uintptr_t t = (uintptr_t) target;
    uintptr_t pageStart = t & ~(uintptr_t) (page - 1);
    if (mprotect((void *) pageStart, page * 2, PROT_READ | PROT_WRITE | PROT_EXEC) != 0) {
        laneLog("hook[%s] mprotect failed: %d", name, errno);
        return 0;
    }
    void *tramp = mmap(0, 64, PROT_READ | PROT_WRITE | PROT_EXEC,
                       MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (tramp == MAP_FAILED) {
        laneLog("hook[%s] mmap failed", name);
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
    int slot = g_laneHookCount++;
    g_laneHooks[slot].target = target;
    g_laneHooks[slot].tramp = tramp;
    g_laneHooks[slot].name = name;
    laneLog("hook[%s] target=%p tramp=%p", name, target, tramp);
    return 1;
}

static void *g_tramp_naviVisChanged = 0;
static void *g_tramp_naviUv = 0;
static void *g_tramp_naviShowHmi = 0;
static void *g_tramp_naviHideHmi = 0;
static void *g_tramp_naviShow = 0;
static void *g_tramp_naviHide = 0;
static void *g_tramp_cruiseUv = 0;
static void *g_tramp_cruiseShowHmi = 0;
static void *g_tramp_cruiseHideHmi = 0;
static void *g_tramp_cruiseShow = 0;
static void *g_tramp_cruiseHide = 0;
static void *g_tramp_hslNotify = 0;

/* hmi::OnTrafficLaneVisibleChanged(bool) —�?导航主屏车道指引可见性（UpdateVisible 计算值） */
__attribute__((noinline))
static void laneNaviVisHook(int vis) {
    __sync_add_and_fetch(&g_cVis, 1);
    int v = vis & 1;
    if (v != g_naviVis) {
        g_naviVis = v;
        __sync_add_and_fetch(&g_naviVisEvents, 1);
        laneLog("MAIN-NAVI visible=%d", v);
        laneNotifyJava(1, v, 0);
    }
    if (g_tramp_naviVisChanged != 0) {
        ((void (*)(int)) g_tramp_naviVisChanged)(vis);
    }
}

/* hmi::CLaneInfoComponent::UpdateVisible() 诊断：打�?allow/has/force 字段 */
__attribute__((noinline))
static void laneNaviUvHook(void *thiz) {
    __sync_add_and_fetch(&g_cNaviUv, 1);
    if (g_tramp_naviUv != 0) {
        ((void (*)(void *)) g_tramp_naviUv)(thiz);
    }
    if (thiz == 0) {
        return;
    }
    int allow = *(volatile unsigned char *) ((char *) thiz + 0x380);
    int has = *(volatile unsigned char *) ((char *) thiz + 0x381);
    void *view = *(void **) ((char *) thiz + 0x258);
    uintptr_t f1 = *(volatile uintptr_t *) ((char *) thiz + 0x388);
    uintptr_t f2 = *(volatile uintptr_t *) ((char *) thiz + 0x390);
    int force = ((f1 != 0) || (f2 != 0)) ? 1 : 0;
    if (allow != g_lastNaviAllow || has != g_lastNaviHas || force != g_lastNaviForce) {
        g_lastNaviAllow = allow;
        g_lastNaviHas = has;
        g_lastNaviForce = force;
        laneLog("NAVI-UV allow=%d has=%d force=%d view=%p", allow, has, force, view);
    }
}

__attribute__((noinline))
static void laneNaviShowHmiHook(void *thiz) {
    __sync_add_and_fetch(&g_cNaviShowHmi, 1);
    laneLog("NAVI show-HMI");
    laneNotifyJava(3, 1, 0);
    if (g_tramp_naviShowHmi != 0) {
        ((void (*)(void *)) g_tramp_naviShowHmi)(thiz);
    }
}

__attribute__((noinline))
static void laneNaviHideHmiHook(void *thiz) {
    __sync_add_and_fetch(&g_cNaviHideHmi, 1);
    laneLog("NAVI hide-HMI");
    laneNotifyJava(3, 0, 0);
    if (g_tramp_naviHideHmi != 0) {
        ((void (*)(void *)) g_tramp_naviHideHmi)(thiz);
    }
}

__attribute__((noinline))
static void laneNaviShowHook(void *thiz) {
    __sync_add_and_fetch(&g_cNaviShow, 1);
    if (g_tramp_naviShow != 0) {
        ((void (*)(void *)) g_tramp_naviShow)(thiz);
    }
}

__attribute__((noinline))
static void laneNaviHideHook(void *thiz) {
    __sync_add_and_fetch(&g_cNaviHide, 1);
    if (g_tramp_naviHide != 0) {
        ((void (*)(void *)) g_tramp_naviHide)(thiz);
    }
}

/* 巡航主屏车道指引：CCruiseLaneInfoComponent::UpdateVisible() 里算 visible = allow && has */
__attribute__((noinline))
static void laneCruiseUvHook(void *thiz) {
    __sync_add_and_fetch(&g_cCruiseUv, 1);
    if (g_tramp_cruiseUv != 0) {
        ((void (*)(void *)) g_tramp_cruiseUv)(thiz);
    }
    if (thiz == 0) {
        return;
    }
    void *view = *(void **) ((char *) thiz + 0x250);
    uintptr_t f1 = *(volatile uintptr_t *) ((char *) thiz + 0x380);
    uintptr_t f2 = *(volatile uintptr_t *) ((char *) thiz + 0x388);
    if (view == 0 || f1 != 0 || f2 != 0) {
        return;
    }
    int allow = *(volatile unsigned char *) ((char *) thiz + 0x378);
    int has = *(volatile unsigned char *) ((char *) thiz + 0x379);
    int v = (allow && has) ? 1 : 0;
    if (v != g_cruiseVis) {
        g_cruiseVis = v;
        __sync_add_and_fetch(&g_cruiseVisEvents, 1);
        laneLog("MAIN-CRUISE visible=%d (allow=%d has=%d view=%p)", v, allow, has, view);
        laneNotifyJava(2, v, 0);
    }
}

__attribute__((noinline))
static void laneCruiseShowHmiHook(void *thiz) {
    __sync_add_and_fetch(&g_cCruiseShowHmi, 1);
    laneLog("CRUISE show-HMI");
    laneNotifyJava(4, 1, 0);
    if (g_tramp_cruiseShowHmi != 0) {
        ((void (*)(void *)) g_tramp_cruiseShowHmi)(thiz);
    }
}

__attribute__((noinline))
static void laneCruiseHideHmiHook(void *thiz) {
    __sync_add_and_fetch(&g_cCruiseHideHmi, 1);
    laneLog("CRUISE hide-HMI");
    laneNotifyJava(4, 0, 0);
    if (g_tramp_cruiseHideHmi != 0) {
        ((void (*)(void *)) g_tramp_cruiseHideHmi)(thiz);
    }
}

__attribute__((noinline))
static void laneCruiseShowHook(void *thiz) {
    __sync_add_and_fetch(&g_cCruiseShow, 1);
    if (g_tramp_cruiseShow != 0) {
        ((void (*)(void *)) g_tramp_cruiseShow)(thiz);
    }
}

__attribute__((noinline))
static void laneCruiseHideHook(void *thiz) {
    __sync_add_and_fetch(&g_cCruiseHide, 1);
    if (g_tramp_cruiseHide != 0) {
        ((void (*)(void *)) g_tramp_cruiseHide)(thiz);
    }
}

/* ---------- 车道数据源（bl::LaneInfo）抓�?---------- */
#define LANE_REC_MAX 48
#define LANE_RAW_SIZE 0x130

typedef struct LaneRec {
    unsigned long long ts;
    int receiver;
    int active;
    int pad;
    void *lane;
    unsigned char raw[LANE_RAW_SIZE];
} LaneRec;

static LaneRec g_laneRecs[LANE_REC_MAX];
static volatile int g_laneNotifyCalls = 0;

/* hsl::GuideInfoExport::OnNotifyLaneInfo(ENDataReceiver_, ENaviActiveType_,
 *                                        const bl::LaneInfo&, const bl::TollGateInfo&)
 * 注意：这是成员函数，x0=this（函数体未使用），w1=receiver，w2=activeType�? *       x3=&bl::LaneInfo，x4=&bl::TollGateInfo�?*/
__attribute__((noinline))
static void laneHslNotifyHook(void *thiz, int receiver, int active, void *lane, void *toll) {
    __sync_add_and_fetch(&g_cHslNotify, 1);
    int n = __sync_add_and_fetch(&g_laneNotifyCalls, 1);
    if (n <= LANE_REC_MAX) {
        LaneRec *rec = &g_laneRecs[n - 1];
        memset(rec, 0, sizeof(*rec));
        rec->ts = (unsigned long long) clock();
        rec->receiver = receiver;
        rec->active = active;
        rec->lane = lane;
        if (lane != 0 && isReadable((uintptr_t) lane, LANE_RAW_SIZE)) {
            memcpy(rec->raw, lane, LANE_RAW_SIZE);
        }
    }
    if (n <= 8) {
        if (lane != 0 && isReadable((uintptr_t) lane, 0x110)) {
            int *p = (int *) lane;
            laneLog("HSL-NOTIFY recv=%d active=%d lane=%p counts %d/%d/%d/%d/%d/%d",
                    receiver, active, lane,
                    p[0x0c / 4], p[0x2c / 4], p[0x4c / 4], p[0x6c / 4], p[0xac / 4],
                    p[0x104 / 4]);
        } else {
            laneLog("HSL-NOTIFY recv=%d active=%d lane=%p unreadable", receiver, active, lane);
        }
    }
    if (g_tramp_hslNotify != 0) {
        ((void (*)(void *, int, int, void *, void *)) g_tramp_hslNotify)(
                thiz, receiver, active, lane, toll);
    }
}

typedef struct BaseFind {
    const char *name;
    uintptr_t base;
    uintptr_t found;
} BaseFind;

static int findLibBaseCb(struct dl_phdr_info *info, size_t size, void *data) {
    (void) size;
    BaseFind *bf = (BaseFind *) data;
    if (info->dlpi_name == 0 || strstr(info->dlpi_name, bf->name) == 0) {
        return 0;
    }
    bf->base = (uintptr_t) info->dlpi_addr;
    bf->found = 1;
    return 1;
}

static uintptr_t libBase(const char *name) {
    BaseFind bf;
    memset(&bf, 0, sizeof(bf));
    bf.name = name;
    dl_iterate_phdr(findLibBaseCb, &bf);
    return bf.found ? bf.base : 0;
}

static void *dlopenNoLoad(const char *name) {
    void *h = dlopen(name, RTLD_NOW | RTLD_NOLOAD | RTLD_GLOBAL);
    if (h == 0) {
        h = dlopen(name, RTLD_NOW | RTLD_GLOBAL);
    }
    return h;
}

/* ---------- v296 试验：仪表全程路况细条（CrossView 进度条）隐藏 ---------- */
static volatile int g_cvBarForce = -1;   /* -1=恢复原生；>=0=强制高度 */
static volatile int g_cvBarHits = 0;
static volatile int g_cvBarLogs = 0;
static void (*g_tramp_cvBarHeight)(void *, int, int) = 0;

__attribute__((noinline))
static void laneCvBarHeightHook(void *thiz, int engine, int height) {
    int force = g_cvBarForce;
    if (force >= 0) {
        __sync_add_and_fetch(&g_cvBarHits, 1);
        if (g_cvBarLogs < 30) {
            g_cvBarLogs++;
            laneLog("CVBAR engine=%d orig=%d -> %d hits=%d", engine, height, force,
                    g_cvBarHits);
        }
        height = force;
    }
    if (g_tramp_cvBarHeight != 0) {
        g_tramp_cvBarHeight(thiz, engine, height);
    }
}

/* 立即下发一次（避免 HMI 在钩子安装前已经设过高度） */
static void laneCvBarSetNow(int h) {
    uintptr_t hbase = libBase("libhsl.so");
    if (hbase == 0) {
        return;
    }
    void *(*getInst)(void) = (void *(*)(void)) (hbase + MS_GET_INSTANCE);
    void *inst = getInst();
    if (inst == 0) {
        return;
    }
    void (*setH)(void *, int, int) =
            (void (*)(void *, int, int)) (hbase + MS_CV_PROGRESS_HEIGHT);
    setH(inst, 5, h);   /* engine 5 = 仪表大屏（真车/模拟器均为 5） */
    laneLog("CVBAR apply now h=%d engine=5", h);
}

static void laneCvBarApplyNow(void) {
    if (g_cvBarForce >= 0) {
        laneCvBarSetNow(g_cvBarForce);
    }
}

static int installMainLaneHooks(void) {
    if (g_laneHookInstalled) {
        return 1;
    }
    void *ha = dlopenNoLoad("libautonavi.so");
    if (ha == 0) {
        laneLog("dlopen libautonavi failed: %s", dlerror());
        return 0;
    }
    uintptr_t base = libBase("libautonavi.so");
    if (base == 0) {
        laneLog("libautonavi base not found");
        return 0;
    }
    void *hh = dlopenNoLoad("libhsl.so");
    uintptr_t hbase = libBase("libhsl.so");
    if (hh == 0 || hbase == 0) {
        laneLog("libhsl not loaded (h=%p base=%p)", hh, (void *) hbase);
    }

    int ok = 0;
    if (laneHookPatch((void *) (base + LANE_NAVI_VIS_CHANGED),
                      (void *) laneNaviVisHook, "naviVisChanged")) {
        g_tramp_naviVisChanged = g_laneHooks[g_laneHookCount - 1].tramp;
        ok++;
    }
    if (laneHookPatch((void *) (base + LANE_NAVI_UV),
                      (void *) laneNaviUvHook, "naviUpdateVisible")) {
        g_tramp_naviUv = g_laneHooks[g_laneHookCount - 1].tramp;
        ok++;
    }
    if (laneHookPatch((void *) (base + LANE_NAVI_SHOW_HMI),
                      (void *) laneNaviShowHmiHook, "naviShowHMI")) {
        g_tramp_naviShowHmi = g_laneHooks[g_laneHookCount - 1].tramp;
        ok++;
    }
    if (laneHookPatch((void *) (base + LANE_NAVI_HIDE_HMI),
                      (void *) laneNaviHideHmiHook, "naviHideHMI")) {
        g_tramp_naviHideHmi = g_laneHooks[g_laneHookCount - 1].tramp;
        ok++;
    }
    if (laneHookPatch((void *) (base + LANE_NAVI_SHOW),
                      (void *) laneNaviShowHook, "naviShow")) {
        g_tramp_naviShow = g_laneHooks[g_laneHookCount - 1].tramp;
        ok++;
    }
    if (laneHookPatch((void *) (base + LANE_NAVI_HIDE),
                      (void *) laneNaviHideHook, "naviHide")) {
        g_tramp_naviHide = g_laneHooks[g_laneHookCount - 1].tramp;
        ok++;
    }
    if (laneHookPatch((void *) (base + LANE_CRUISE_UV),
                      (void *) laneCruiseUvHook, "cruiseUpdateVisible")) {
        g_tramp_cruiseUv = g_laneHooks[g_laneHookCount - 1].tramp;
        ok++;
    }
    if (laneHookPatch((void *) (base + LANE_CRUISE_SHOW_HMI),
                      (void *) laneCruiseShowHmiHook, "cruiseShowHMI")) {
        g_tramp_cruiseShowHmi = g_laneHooks[g_laneHookCount - 1].tramp;
        ok++;
    }
    if (laneHookPatch((void *) (base + LANE_CRUISE_HIDE_HMI),
                      (void *) laneCruiseHideHmiHook, "cruiseHideHMI")) {
        g_tramp_cruiseHideHmi = g_laneHooks[g_laneHookCount - 1].tramp;
        ok++;
    }
    if (laneHookPatch((void *) (base + LANE_CRUISE_SHOW),
                      (void *) laneCruiseShowHook, "cruiseShow")) {
        g_tramp_cruiseShow = g_laneHooks[g_laneHookCount - 1].tramp;
        ok++;
    }
    if (laneHookPatch((void *) (base + LANE_CRUISE_HIDE),
                      (void *) laneCruiseHideHook, "cruiseHide")) {
        g_tramp_cruiseHide = g_laneHooks[g_laneHookCount - 1].tramp;
        ok++;
    }
    if (hbase != 0) {
        if (laneHookPatch((void *) (hbase + LANE_HSL_NOTIFY),
                          (void *) laneHslNotifyHook, "hslNotifyLane")) {
            g_tramp_hslNotify = g_laneHooks[g_laneHookCount - 1].tramp;
            ok++;
        }
        if (laneHookPatch((void *) (hbase + MS_CV_PROGRESS_HEIGHT),
                          (void *) laneCvBarHeightHook, "msCvProgressHeight")) {
            g_tramp_cvBarHeight = g_laneHooks[g_laneHookCount - 1].tramp;
            ok++;
        }
        laneCvBarApplyNow();
    }

    g_laneHookInstalled = ok > 0 ? 1 : 0;
    laneLog("installMainLaneHooks ok=%d base=%p hslbase=%p", ok, (void *) base,
            (void *) hbase);
    return g_laneHookInstalled;
}

JNIEXPORT jboolean JNICALL
Java_com_dsheta_NativeBridge_nativeInstallMainLaneHooks(JNIEnv *env, jclass clazz, jclass sink) {
    (void) clazz;
    if (g_laneVm == 0) {
        (*env)->GetJavaVM(env, &g_laneVm);
    }
    if (sink != 0) {
        if (g_laneSinkCls != 0) {
            (*env)->DeleteGlobalRef(env, g_laneSinkCls);
            g_laneSinkCls = 0;
        }
        g_laneSinkCls = (jclass) (*env)->NewGlobalRef(env, sink);
        g_laneSinkMid = (*env)->GetStaticMethodID(env, sink, "onNativeMainLane", "(III)V");
        if (g_laneSinkMid == 0) {
            (*env)->ExceptionClear(env);
            laneLog("sink method onNativeMainLane not found");
        }
    }
    int ok = installMainLaneHooks();
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeMainLaneHooksInstalled(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return g_laneHookInstalled ? g_laneHookCount : 0;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeMainLaneState(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return (g_naviVis + 1) | ((g_cruiseVis + 1) << 2) | (g_laneHookInstalled << 4);
}

JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeMainLaneLogStats(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    laneLog("state naviVis=%d cruiseVis=%d naviEvents=%d cruiseEvents=%d notify=%d",
            g_naviVis, g_cruiseVis, g_naviVisEvents, g_cruiseVisEvents, g_laneNotifyCalls);
    laneLog("calls naviVisChanged=%d naviUV=%d naviShowHMI=%d naviHideHMI=%d "
            "naviShow=%d naviHide=%d cruiseUV=%d cruiseShowHMI=%d cruiseHideHMI=%d "
            "cruiseShow=%d cruiseHide=%d hslNotify=%d",
            g_cVis, g_cNaviUv, g_cNaviShowHmi, g_cNaviHideHmi,
            g_cNaviShow, g_cNaviHide, g_cCruiseUv, g_cCruiseShowHmi,
            g_cCruiseHideHmi, g_cCruiseShow, g_cCruiseHide, g_cHslNotify);
    for (int i = 0; i < g_laneHookCount; i++) {
        laneLog("  hook[%d] %s target=%p", i,
                g_laneHooks[i].name ? g_laneHooks[i].name : "?",
                g_laneHooks[i].target);
    }
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeDumpLaneData(JNIEnv *env, jclass clazz, jstring path) {
    const char *p = 0;
    if (path != 0) {
        p = (*env)->GetStringUTFChars(env, path, 0);
    }
    if (p == 0) {
        return -1;
    }
    FILE *f = fopen(p, "wb");
    int written = 0;
    if (f != 0) {
        int total = g_laneNotifyCalls;
        if (total > LANE_REC_MAX) {
            total = LANE_REC_MAX;
        }
        for (int i = 0; i < total; i++) {
            if (fwrite(&g_laneRecs[i], 1, sizeof(LaneRec), f) == sizeof(LaneRec)) {
                written++;
            }
        }
        fclose(f);
    }
    laneLog("dumpLaneData -> %s recs=%d", p, written);
    (*env)->ReleaseStringUTFChars(env, path, p);
    return written;
}

/* v296 试验：设置/清除仪表全程路况细条强制高度（-1=恢复原生） */
JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeSetCvBarForce(JNIEnv *env, jclass clazz, jint v) {
    (void) env;
    (void) clazz;
    int old = g_cvBarForce;
    g_cvBarForce = (v >= 0) ? (int) v : -1;
    laneLog("CVBAR set force %d -> %d", old, g_cvBarForce);
    if (g_cvBarForce >= 0) {
        laneCvBarApplyNow();
    } else {
        /* 恢复原生：以实测典型高度 10 重新下发一次，方便调参勾/去掉立刻 A/B */
        laneCvBarSetNow(10);
    }
}
