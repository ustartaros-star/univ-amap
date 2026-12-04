/* ds_maneuver_hook.c — 主屏"随后"图标来源探针（v286）
 *
 * 主屏导航卡（ui_surface 原生绘制）不经过 libCommon 的 GuideInfoCard::GetOfflineManeuverIcon，
 * 这里钩 libhsl 的 maneuver 图标相关导出函数，确认主屏图标的真实来源：
 *   GINFO_NOTIFYProtocolHmiToAl::ManeuverIconNotifyHmiToAl(tagAManeuverIconData*)
 *   GuideInfoExport::OnShowNaviManeuver(bl::ManeuverInfo const&)
 *   GuideInfoExport::ExportManeuverIcon(bl::ManeuverInfo const&)
 */
#include <stdint.h>
#include <dlfcn.h>
#include <string.h>
#include <link.h>

#define MV_MAX 4

typedef void (*mv_ptr_fn)(void *);
typedef void (*mv_notify_fn)(void *);

static mv_ptr_fn g_mvShowTramp[MV_MAX];
static mv_ptr_fn g_mvExportTramp[MV_MAX];
static mv_notify_fn g_mvNotifyTramp[MV_MAX];
static int g_mvShowCount = 0, g_mvExportCount = 0, g_mvNotifyCount = 0;
static volatile int g_mvInstalled = 0;
static volatile int g_mvLogBudget = 40;

static void mvLog(const char *fmt, ...) {
    char buf[260];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    __android_log_print(ANDROID_LOG_WARN, "DshManeuver", "%s", buf);
    dshLogWrite("Maneuver", "%s", buf);
}

static void mvDump(const char *tag, void *p) {
    if (p == 0) {
        mvLog("%s null", tag);
        return;
    }
    const uint32_t *w = (const uint32_t *) p;
    mvLog("%s ptr=%p [%u,%u,%u,%u,%u,%u,%u,%u]", tag, p,
          w[0], w[1], w[2], w[3], w[4], w[5], w[6], w[7]);
}

static void mvShowHook0(void *a) { if (g_mvLogBudget > 0) { g_mvLogBudget--; mvDump("OnShowNaviManeuver", a); } if (g_mvShowTramp[0]) g_mvShowTramp[0](a); }
static void mvShowHook1(void *a) { if (g_mvLogBudget > 0) { g_mvLogBudget--; mvDump("OnShowNaviManeuver2", a); } if (g_mvShowTramp[1]) g_mvShowTramp[1](a); }
static void mvExportHook0(void *a) { if (g_mvLogBudget > 0) { g_mvLogBudget--; mvDump("ExportManeuverIcon", a); } if (g_mvExportTramp[0]) g_mvExportTramp[0](a); }
static void mvExportHook1(void *a) { if (g_mvLogBudget > 0) { g_mvLogBudget--; mvDump("ExportManeuverIcon2", a); } if (g_mvExportTramp[1]) g_mvExportTramp[1](a); }
static void mvNotifyHook0(void *a) { if (g_mvLogBudget > 0) { g_mvLogBudget--; mvDump("ManeuverIconNotify", a); } if (g_mvNotifyTramp[0]) g_mvNotifyTramp[0](a); }
static void mvNotifyHook1(void *a) { if (g_mvLogBudget > 0) { g_mvLogBudget--; mvDump("ManeuverIconNotify2", a); } if (g_mvNotifyTramp[1]) g_mvNotifyTramp[1](a); }

static void *mvShowHooks[2] = {(void *) mvShowHook0, (void *) mvShowHook1};
static void *mvExportHooks[2] = {(void *) mvExportHook0, (void *) mvExportHook1};
static void *mvNotifyHooks[2] = {(void *) mvNotifyHook0, (void *) mvNotifyHook1};

static int mvSafe(void *target) {
    if (target == 0) return 0;
    uint32_t *p = (uint32_t *) target;
    for (int k = 0; k < 4; k++) {
        uint32_t w = p[k];
        if ((w & 0x7C000000u) == 0x14000000u) return 0;
        if ((w & 0x1F000000u) == 0x10000000u) return 0;
        if ((w & 0x7E000000u) == 0x34000000u) return 0;
        if ((w & 0x7E000000u) == 0x36000000u) return 0;
        if ((w & 0x3B000000u) == 0x18000000u) return 0;
    }
    return 1;
}

static void mvHookLib(const char *path) {
    void *h = dlopen(path, RTLD_NOW);
    if (h == 0) return;
    void *ps = dlsym(h, "_ZN3hsl15GuideInfoExport18OnShowNaviManeuverERKN2bl12ManeuverInfoE");
    if (ps && mvSafe(ps) && g_mvShowCount < 2) {
        int idx = g_mvShowCount;
        if (laneHookPatch(ps, mvShowHooks[idx], "Maneuver.OnShowNaviManeuver")) {
            g_mvShowTramp[idx] = (mv_ptr_fn) g_laneHooks[g_laneHookCount - 1].tramp;
            g_mvShowCount++;
            mvLog("hook OnShowNaviManeuver @ %s", path);
        }
    }
    void *pe = dlsym(h, "_ZN3hsl15GuideInfoExport18ExportManeuverIconERKN2bl12ManeuverInfoE");
    if (pe && mvSafe(pe) && g_mvExportCount < 2) {
        int idx = g_mvExportCount;
        if (laneHookPatch(pe, mvExportHooks[idx], "Maneuver.ExportManeuverIcon")) {
            g_mvExportTramp[idx] = (mv_ptr_fn) g_laneHooks[g_laneHookCount - 1].tramp;
            g_mvExportCount++;
            mvLog("hook ExportManeuverIcon @ %s", path);
        }
    }
    void *pn = dlsym(h, "_ZN3hsl27GINFO_NOTIFYProtocolHmiToAl25ManeuverIconNotifyHmiToAlEP20tagAManeuverIconData");
    if (pn && mvSafe(pn) && g_mvNotifyCount < 2) {
        int idx = g_mvNotifyCount;
        if (laneHookPatch(pn, mvNotifyHooks[idx], "Maneuver.ManeuverIconNotify")) {
            g_mvNotifyTramp[idx] = (mv_notify_fn) g_laneHooks[g_laneHookCount - 1].tramp;
            g_mvNotifyCount++;
            mvLog("hook ManeuverIconNotify @ %s", path);
        }
    }
}

static int mvPhdrCb(struct dl_phdr_info *info, size_t size, void *data) {
    (void) size; (void) data;
    if (info->dlpi_name && strstr(info->dlpi_name, "libhsl.so")) {
        mvHookLib(info->dlpi_name);
    }
    return 0;
}

JNIEXPORT jboolean JNICALL
Java_com_dsheta_NativeBridge_nativeInstallManeuverProbe(JNIEnv *env, jclass clazz) {
    (void) env; (void) clazz;
    if (g_mvInstalled) return JNI_TRUE;
    dl_iterate_phdr(mvPhdrCb, 0);
    g_mvInstalled = g_mvShowCount + g_mvExportCount + g_mvNotifyCount;
    mvLog("installManeuverProbe ok=%d (show=%d export=%d notify=%d)",
          g_mvInstalled, g_mvShowCount, g_mvExportCount, g_mvNotifyCount);
    return g_mvInstalled > 0 ? JNI_TRUE : JNI_FALSE;
}
