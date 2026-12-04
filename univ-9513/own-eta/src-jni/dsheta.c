#include <jni.h>
#include <dlfcn.h>
#include <link.h>
#include <sys/mman.h>
#include <unistd.h>
#include <string.h>
#include <stdio.h>
#include <stdint.h>
#include <stdlib.h>
#include <time.h>
#include <errno.h>
#include <android/log.h>
#include "ds_crash_dump.c"   /* v299 诊断（信号转储+面包屑） */

#define LOG_TAG "DshSapaHook"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

typedef void (*SapaInfoFn)(void *thiz, const void *data);

static char g_dumpPath[512];
static SapaInfoFn g_orig = 0;
static int g_installed = 0;
static volatile int g_dumpCount = 0;
static volatile int g_replaced = 0;

/* ---------- 模块信息 ---------- */
#define MAX_RANGES 8
typedef struct ModInfo {
    uintptr_t base;
    uintptr_t textStart;
    uintptr_t textEnd;
    int rangeCount;
    uintptr_t rangeStart[MAX_RANGES];
    uintptr_t rangeEnd[MAX_RANGES];
    int found;
} ModInfo;

static int findLibhsl(struct dl_phdr_info *info, size_t size, void *data) {
    (void) size;
    ModInfo *mi = (ModInfo *) data;
    if (info->dlpi_name == 0 || strstr(info->dlpi_name, "libhsl.so") == 0) {
        return 0;
    }
    mi->base = (uintptr_t) info->dlpi_addr;
    for (int i = 0; i < info->dlpi_phnum; i++) {
        const ElfW(Phdr) *ph = &info->dlpi_phdr[i];
        if (ph->p_type != PT_LOAD) {
            continue;
        }
        uintptr_t s = mi->base + ph->p_vaddr;
        uintptr_t e = s + ph->p_memsz;
        if (ph->p_flags & PF_X) {
            mi->textStart = s;
            mi->textEnd = e;
        } else if (mi->rangeCount < MAX_RANGES) {
            mi->rangeStart[mi->rangeCount] = s;
            mi->rangeEnd[mi->rangeCount] = e;
            mi->rangeCount++;
        }
    }
    mi->found = 1;
    return 1;
}

static int makeWritable(void *addr, size_t len) {
    long page = sysconf(_SC_PAGESIZE);
    uintptr_t start = (uintptr_t) addr & ~(uintptr_t) (page - 1);
    uintptr_t end = ((uintptr_t) addr + len + page - 1) & ~(uintptr_t) (page - 1);
    return mprotect((void *) start, end - start, PROT_READ | PROT_WRITE | PROT_EXEC);
}

/* ---------- 钩子本体：dump 引擎 SAPA 响应结构体 ---------- */
__attribute__((noinline))
static void sapaHook(void *thiz, const void *data) {
    int cnt = __sync_add_and_fetch(&g_dumpCount, 1);
    if (g_dumpPath[0] != 0 && data != 0) {
        FILE *f = fopen(g_dumpPath, "wb");
        if (f != 0) {
            unsigned char buf[2048];
            memset(buf, 0, sizeof(buf));
            memcpy(buf, data, sizeof(buf));
            fwrite(buf, 1, sizeof(buf), f);
            fclose(f);
        }
    }
    if (cnt <= 3) {
        LOGW("sapaHook called #%d data=%p thiz=%p", cnt, data, thiz);
    }
    if (g_orig != 0) {
        g_orig(thiz, data);
    }
}

/* ---------- 安装 ---------- */
static int installHook(const char *dumpPath) {
    if (g_installed) {
        return 1;
    }
    if (dumpPath != 0) {
        strncpy(g_dumpPath, dumpPath, sizeof(g_dumpPath) - 1);
    }
    void *h = dlopen("libhsl.so", RTLD_NOW | RTLD_NOLOAD | RTLD_GLOBAL);
    if (h == 0) {
        h = dlopen("libhsl.so", RTLD_NOW | RTLD_GLOBAL);
    }
    if (h == 0) {
        LOGW("dlopen libhsl failed: %s", dlerror());
        return 0;
    }
    SapaInfoFn target = (SapaInfoFn) dlsym(h,
            "_ZN3hsl11VRRouteImpl16OnObtainSAPAInfoERKN2bl23SAPAInquireResponseDataE");
    void *thunk = dlsym(h,
            "_ZThn48_N3hsl11VRRouteImpl16OnObtainSAPAInfoERKN2bl23SAPAInquireResponseDataE");
    if (target == 0) {
        LOGW("dlsym OnObtainSAPAInfo failed: %s", dlerror());
        return 0;
    }
    ModInfo mi;
    memset(&mi, 0, sizeof(mi));
    dl_iterate_phdr(findLibhsl, &mi);
    if (!mi.found || mi.rangeCount == 0 || mi.textStart == 0) {
        LOGW("libhsl module not found (found=%d)", mi.found);
        return 0;
    }
    LOGW("libhsl base=%p text=[%p,%p) ranges=%d target=%p thunk=%p", (void *) mi.base,
         (void *) mi.textStart, (void *) mi.textEnd, mi.rangeCount,
         (void *) target, thunk);

    uintptr_t candidates[2];
    candidates[0] = (uintptr_t) target;
    candidates[1] = (uintptr_t) thunk;
    int replaced = 0;
    for (int r = 0; r < mi.rangeCount && replaced < 8; r++) {
        uintptr_t p = (mi.rangeStart[r] + 7) & ~(uintptr_t) 7;
        while (p + 8 <= mi.rangeEnd[r]) {
            uintptr_t v = *(uintptr_t *) p;
            int match = 0;
            for (int c = 0; c < 2; c++) {
                if (candidates[c] != 0 && v == candidates[c]) {
                    match = 1;
                }
            }
            if (match) {
                int vtableLike = 0;
                for (int k = -2; k <= 2; k++) {
                    if (k == 0) {
                        continue;
                    }
                    uintptr_t q = *(uintptr_t *) (p + k * 8);
                    if (q >= mi.textStart && q < mi.textEnd) {
                        vtableLike = 1;
                    }
                }
                if (vtableLike) {
                    if (makeWritable((void *) p, 8) == 0) {
                        if (g_orig == 0) {
                            g_orig = (SapaInfoFn) v;
                        }
                        *(uintptr_t *) p = (uintptr_t) sapaHook;
                        replaced++;
                        LOGW("hook slot patched at %p (orig=%p)", (void *) p, (void *) v);
                    } else {
                        LOGW("mprotect failed at %p: %d", (void *) p, errno);
                    }
                }
            }
            p += 8;
        }
    }
    g_replaced = replaced;
    g_installed = replaced > 0 ? 1 : 0;
    LOGW("installHook done replaced=%d installed=%d", replaced, g_installed);
    return g_installed;
}

JNIEXPORT jboolean JNICALL
Java_com_dsheta_NativeBridge_nativeInstallSapaHook(JNIEnv *env, jclass clazz,
                                                   jstring dumpPath) {
    const char *path = dumpPath == 0 ? 0 : (*env)->GetStringUTFChars(env, dumpPath, 0);
    int ok = installHook(path);
    if (path != 0) {
        (*env)->ReleaseStringUTFChars(env, dumpPath, path);
    }
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeSapaHookStats(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return g_dumpCount;
}

#include "dsheta_scan.c"
#include "ds_convert_hook.c"
#include "ds_facility_hook.c"

#include "ds_asvg_hook.c"

#include "ds_svg_tool.c"

#include "ds_fac_capture.c"

#include "ds_safe_scan.c"

#include "ds_json_extract.c"

#include "ds_safe_scan16.c"

#include "ds_fill_hook.c"
#include "ds_scale_hook.c"
#include "ds_log.c"
#include "ds_lane_main_hook.c"
#include "ds_view_probe.c"
#include "ds_overspeed_hook.c"
#include "ds_navi_signal.c"
#include "ds_iconmap.c"
