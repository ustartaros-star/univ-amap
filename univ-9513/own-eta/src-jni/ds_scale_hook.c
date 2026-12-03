/* ds_scale_hook.c — 构造函数读 map_scale.txt，异步装 cJSON 钩子覆盖 MapScaleConfig */
#include <dlfcn.h>
#include <string.h>
#include <stdint.h>
#include <stdio.h>
#include <unistd.h>
#include <pthread.h>

static volatile int g_scaleValue = 0;
static volatile int g_scaleHits = 0;
static volatile int g_scaleInstalled = 0;

typedef void *(*GetObjFn)(void *object, const char *name);

static void *hookGetObjectItem(void *object, const char *name) {
    GetObjFn fn = (GetObjFn) hookTrampoline(7);
    void *node = fn(object, name);
    int v = g_scaleValue;
    if (node != 0 && name != 0 && v > 0 && strcmp(name, "MapScaleConfig") == 0) {
        __sync_add_and_fetch(&g_scaleHits, 1);
        *(int *) ((char *) node + 0x28) = v;
        *(double *) ((char *) node + 0x30) = (double) v;
    }
    return node;
}

static int g_baseUtilsFound = 0;
static uintptr_t g_baseUtilsBase = 0;

static int cbFindBaseUtils(struct dl_phdr_info *info, size_t size, void *data) {
    (void) size;
    (void) data;
    if (info->dlpi_name != 0 && strstr(info->dlpi_name, "libbase_utils.so") != 0) {
        g_baseUtilsBase = (uintptr_t) info->dlpi_addr;
        g_baseUtilsFound = 1;
        return 1;
    }
    return 0;
}

static void *resolveGetObj(void) {
    void *p = dlsym(RTLD_DEFAULT, "asl_cJSON_GetObjectItem");
    if (p != 0) {
        return p;
    }
    g_baseUtilsFound = 0;
    dl_iterate_phdr(cbFindBaseUtils, 0);
    if (g_baseUtilsFound) {
        return (void *) (g_baseUtilsBase + 0x3ad1a4UL);
    }
    return 0;
}

static int dsInstallScaleHook(void) {
    if (g_scaleInstalled) {
        return 1;
    }
    void *target = resolveGetObj();
    if (target == 0) {
        return 0;
    }
    g_scaleInstalled = installInlineHook(target, (void *) hookGetObjectItem, 7);
    LOGW("scale hook installed=%d target=%p value=%d", g_scaleInstalled, target, g_scaleValue);
    return g_scaleInstalled;
}

static int readScaleFile(void) {
    const char *paths[] = {
            "/data/user/0/com.autonavi.amapauto/files/map_scale.txt",
            "/data/data/com.autonavi.amapauto/files/map_scale.txt",
            0
    };
    int i;
    for (i = 0; paths[i] != 0; i++) {
        FILE *f = fopen(paths[i], "r");
        if (f == 0) {
            continue;
        }
        int v = 0;
        if (fscanf(f, "%d", &v) == 1) {
            fclose(f);
            if (v >= 5 && v <= 20) {
                return v;
            }
            return 0;
        }
        fclose(f);
    }
    return 0;
}

static void scaleReinit(void) {
    typedef void *(*GetInstFn)(void);
    typedef void (*InitFn)(void *);
    void *gi = dlsym(RTLD_DEFAULT,
                     "_ZN18NS_MultiScreenBase18AutoConfigJsonData11GetInstanceEv");
    void *ii = dlsym(RTLD_DEFAULT,
                     "_ZN18NS_MultiScreenBase18AutoConfigJsonData4InitEv");
    if (gi == 0 || ii == 0) {
        LOGW("scale hook: reinit syms missing");
        return;
    }
    void *inst = ((GetInstFn) gi)();
    ((InitFn) ii)(inst);
    LOGW("scale hook: reinit done value=%d", g_scaleValue);
}

static void *scaleWatchThread(void *arg) {
    int last = -1;
    int i;
    (void) arg;
    for (i = 0; i < 300 && !g_scaleInstalled; i++) {
        if (dsInstallScaleHook()) {
            break;
        }
        usleep(50000);
    }
    LOGW("scale hook: install=%d value=%d", g_scaleInstalled, g_scaleValue);
    while (1) {
        int v = readScaleFile();
        if (v >= 5 && v <= 20 && v != last) {
            last = v;
            g_scaleValue = v;
            LOGW("scale hook: file -> %d (restart required)", v);
        }
        usleep(500000);
    }
    return 0;
}

static void *scaleHookThread(void *arg) {
    (void) arg;
    int i;
    for (i = 0; i < 300 && !g_scaleInstalled; i++) {
        if (dsInstallScaleHook()) {
            break;
        }
        usleep(50000);
    }
    if (!g_scaleInstalled) {
        LOGW("scale hook: install failed after retries");
    }
    return 0;
}

__attribute__((constructor)) static void dsScaleHookCtor(void) {
    g_scaleValue = readScaleFile();
    LOGW("scale hook ctor (disabled): value=%d", g_scaleValue);
    /* 2026-12-02: cJSON 覆盖钩子会在部分启动路径破坏 JSON 解析导致闪退，
       视野控制已改走 setExternalScreenMapStatus 协议，彻底停用该钩子。 */
}

int dsScaleHookStats(void) {
    return (g_scaleHits & 0xffff) | (g_scaleInstalled << 24);
}
