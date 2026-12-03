import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

C = r'''/* ds_scale_hook.c — 构造函数读 map_scale.txt，异步装 cJSON 钩子覆盖 MapScaleConfig */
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
    LOGW("scale hook ctor: value=%d", g_scaleValue);
    if (g_scaleValue > 0) {
        pthread_t th;
        if (pthread_create(&th, 0, scaleHookThread, 0) == 0) {
            pthread_detach(th);
        }
    }
}

int dsScaleHookStats(void) {
    return (g_scaleHits & 0xffff) | (g_scaleInstalled << 24);
}
'''
io.open(os.path.join(own, 'src-jni', 'ds_scale_hook.c'), 'w',
        encoding='utf-8', newline='\n').write(C)
print('ds_scale_hook.c rewritten (ctor only, no JNI)')

# ---- Java: 写 map_scale.txt；不再调用 JNI ----
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = io.open(p, encoding='utf-8').read()

# onCreate 里写一次文件（重启后生效）
old = '''        try {
            NativeBridge.setMapScale(EtaConfig.mapScale);
        } catch (Throwable ignore) {
        }
'''
new = '''        try {
            writeScaleFile(EtaConfig.mapScale);
        } catch (Throwable ignore) {
        }
'''
if old in s:
    s = s.replace(old, new, 1)
    print('onCreate -> writeScaleFile')

# apply 分支
old2 = '''                EtaConfig.applyMapScale(context, mScale);
                NativeBridge.setMapScale(EtaConfig.mapScale);'''
new2 = '''                EtaConfig.applyMapScale(context, mScale);
                writeScaleFile(EtaConfig.mapScale);'''
if old2 in s:
    s = s.replace(old2, new2, 1)
    print('apply -> writeScaleFile')

if 'private static void writeScaleFile' not in s:
    helper = '''
    /** 把视野级别写入文件，供 libdsheta.so 构造函数读取（绕过 JNI）。 */
    private static void writeScaleFile(int v) {
        try {
            java.io.File f = new java.io.File(
                    GuideBridge.appCtx.getFilesDir(), "map_scale.txt");
            java.io.FileOutputStream out = new java.io.FileOutputStream(f, false);
            try {
                out.write(String.valueOf(v).getBytes("UTF-8"));
                out.flush();
            } finally {
                out.close();
            }
            Log.w(TAG, "map_scale.txt = " + v);
        } catch (Throwable t) {
            Log.w(TAG, "writeScaleFile failed", t);
        }
    }
'''
    idx = s.find('    /** 读取当前覆盖配置里的 MapScaleConfig')
    assert idx > 0
    s = s[:idx] + helper + '\n' + s[idx:]
    print('writeScaleFile added')
io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
