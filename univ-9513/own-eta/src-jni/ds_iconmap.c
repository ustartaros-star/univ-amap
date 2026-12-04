/* ds_iconmap.c — 主屏导航卡图标映射探针（v284）
 *
 * 主屏导航卡的"当前/随后"图标由 libCommon 的
 *   GuideInfoCard::GetOfflineManeuverIcon(int icon, int roundabout, int& resId)
 *   GuideBaseInfoCard::GetOfflineManeuverIcon(int icon, int roundabout, int& resId)
 * 决定资源 id（含"灰色分岔"组合图标）。
 *
 * 进程里可能同时加载了系统 libCommon（仪表 HMI）和 APK 自带 libCommon（主屏 UI），
 * 这里用 dl_iterate_phdr 枚举所有 libCommon.so 实例，逐个尝试 hook。
 */
#include <stdint.h>
#include <dlfcn.h>
#include <string.h>
#include <link.h>

#define ICON_MAX_INST 6

/* GetOfflineManeuverIcon(int icon, int roundabout, int& resId) 是静态函数，
 * ABI：x0=icon, w1=roundabout, x2=&resId（x3 未使用）。必须原样转发寄存器。 */
typedef void (*icon_map_fn)(uintptr_t, uintptr_t, uintptr_t);

struct IconHookSlot {
    void *target;
    icon_map_fn tramp;
    const char *tag;
};

static struct IconHookSlot g_iconInfoSlots[ICON_MAX_INST];
static struct IconHookSlot g_iconBaseSlots[ICON_MAX_INST];
static int g_iconInfoCount = 0;
static int g_iconBaseCount = 0;
static int g_iconInfoHooked[ICON_MAX_INST];   /* 与 slots 对应的 hook 编号 */
static int g_iconBaseHooked[ICON_MAX_INST];

static JavaVM *g_iconVm = 0;
static jclass g_iconSinkCls = 0;
static jmethodID g_iconSinkMid = 0;
static volatile int g_iconInstalled = 0;

static void iconLog(const char *fmt, ...) {
    char buf[200];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    __android_log_print(ANDROID_LOG_WARN, "DshIconMap", "%s", buf);
    dshLogWrite("IconMap", "%s", buf);
}

static void iconNotifyJava(int icon, int roundabout, int resId) {
    if (g_iconVm == 0 || g_iconSinkCls == 0 || g_iconSinkMid == 0) {
        return;
    }
    JNIEnv *env = 0;
    jint rc = (*g_iconVm)->GetEnv(g_iconVm, (void **) &env, JNI_VERSION_1_6);
    if (rc != JNI_OK) {
        if ((*g_iconVm)->AttachCurrentThread(g_iconVm, &env, 0) != JNI_OK) {
            return;
        }
    }
    (*env)->CallStaticVoidMethod(env, g_iconSinkCls, g_iconSinkMid, icon, roundabout, resId);
}

static int iconSafePrologue(void *target) {
    if (target == 0) {
        return 0;
    }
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

static void iconCommon(uintptr_t a0, uintptr_t a1, uintptr_t a2, icon_map_fn tramp,
                       const char *tag) {
    int icon = (int) a0;
    int roundabout = (int) a1;
    int *out = (a2 != 0) ? (int *) a2 : 0;
    int before = (out != 0) ? *out : -1;
    if (tramp != 0) {
        tramp(a0, a1, a2);   /* 原样转发 x0/x1/x2，不修改寄存器语义 */
    }
    int after = (out != 0) ? *out : -1;
    dshCrumb("N.iconMap", icon);
    iconLog("%s icon=%d round=%d res=0x%x (was 0x%x)", tag, icon, roundabout, after, before);
    iconNotifyJava(icon, roundabout, after);
}

static void iconInfoHook0(uintptr_t a, uintptr_t b, uintptr_t c) { iconCommon(a, b, c, g_iconInfoSlots[0].tramp, g_iconInfoSlots[0].tag); }
static void iconInfoHook1(uintptr_t a, uintptr_t b, uintptr_t c) { iconCommon(a, b, c, g_iconInfoSlots[1].tramp, g_iconInfoSlots[1].tag); }
static void iconInfoHook2(uintptr_t a, uintptr_t b, uintptr_t c) { iconCommon(a, b, c, g_iconInfoSlots[2].tramp, g_iconInfoSlots[2].tag); }
static void iconInfoHook3(uintptr_t a, uintptr_t b, uintptr_t c) { iconCommon(a, b, c, g_iconInfoSlots[3].tramp, g_iconInfoSlots[3].tag); }
static void iconBaseHook0(uintptr_t a, uintptr_t b, uintptr_t c) { iconCommon(a, b, c, g_iconBaseSlots[0].tramp, g_iconBaseSlots[0].tag); }
static void iconBaseHook1(uintptr_t a, uintptr_t b, uintptr_t c) { iconCommon(a, b, c, g_iconBaseSlots[1].tramp, g_iconBaseSlots[1].tag); }
static void iconBaseHook2(uintptr_t a, uintptr_t b, uintptr_t c) { iconCommon(a, b, c, g_iconBaseSlots[2].tramp, g_iconBaseSlots[2].tag); }
static void iconBaseHook3(uintptr_t a, uintptr_t b, uintptr_t c) { iconCommon(a, b, c, g_iconBaseSlots[3].tramp, g_iconBaseSlots[3].tag); }

static void *iconInfoHooks[4] = {(void *) iconInfoHook0, (void *) iconInfoHook1,
                                 (void *) iconInfoHook2, (void *) iconInfoHook3};
static void *iconBaseHooks[4] = {(void *) iconBaseHook0, (void *) iconBaseHook1,
                                 (void *) iconBaseHook2, (void *) iconBaseHook3};

static int iconTryHookLib(const char *path) {
    void *h = dlopen(path, RTLD_NOW);
    if (h == 0) {
        return 0;
    }
    int ok = 0;
    void *p1 = dlsym(h, "_ZN13GuideInfoCard22GetOfflineManeuverIconEiiRi");
    if (p1 != 0 && iconSafePrologue(p1) && g_iconInfoCount < 4) {
        int idx = g_iconInfoCount;
        if (laneHookPatch(p1, iconInfoHooks[idx], "IconMap.GuideInfoCard")) {
            g_iconInfoSlots[idx].target = p1;
            g_iconInfoSlots[idx].tramp = (icon_map_fn) g_laneHooks[g_laneHookCount - 1].tramp;
            g_iconInfoSlots[idx].tag = "GuideInfoCard";
            g_iconInfoCount++;
            ok++;
            iconLog("hook GuideInfoCard @ %s", path);
        }
    }
    void *p2 = dlsym(h, "_ZN17GuideBaseInfoCard22GetOfflineManeuverIconEiiRi");
    if (p2 != 0 && iconSafePrologue(p2) && g_iconBaseCount < 4) {
        int idx = g_iconBaseCount;
        if (laneHookPatch(p2, iconBaseHooks[idx], "IconMap.GuideBaseInfoCard")) {
            g_iconBaseSlots[idx].target = p2;
            g_iconBaseSlots[idx].tramp = (icon_map_fn) g_laneHooks[g_laneHookCount - 1].tramp;
            g_iconBaseSlots[idx].tag = "GuideBaseInfoCard";
            g_iconBaseCount++;
            ok++;
            iconLog("hook GuideBaseInfoCard @ %s", path);
        }
    }
    return ok;
}

static int iconPhdrCallback(struct dl_phdr_info *info, size_t size, void *data) {
    (void) size;
    (void) data;
    if (info->dlpi_name != 0 && strstr(info->dlpi_name, "libCommon.so") != 0) {
        int ok = iconTryHookLib(info->dlpi_name);
        if (ok > 0) {
            g_iconInstalled += ok;
        }
    }
    return 0;
}

JNIEXPORT jboolean JNICALL
Java_com_dsheta_NativeBridge_nativeInstallIconMap(JNIEnv *env, jclass clazz, jclass sink) {
    (void) clazz;
    if (g_iconInstalled > 0) {
        return JNI_TRUE;
    }
    if (env != 0 && sink != 0) {
        (*env)->GetJavaVM(env, &g_iconVm);
        if (g_iconSinkCls != 0) {
            (*env)->DeleteGlobalRef(env, g_iconSinkCls);
        }
        g_iconSinkCls = (*env)->NewGlobalRef(env, sink);
        g_iconSinkMid = (*env)->GetStaticMethodID(env, sink, "onNativeIcon", "(III)V");
        if (g_iconSinkMid == 0) {
            iconLog("install: onNativeIcon(III)V not found");
            return JNI_FALSE;
        }
    }
    dl_iterate_phdr(iconPhdrCallback, 0);
    iconLog("installIconMap ok=%d", g_iconInstalled);
    return g_iconInstalled > 0 ? JNI_TRUE : JNI_FALSE;
}
