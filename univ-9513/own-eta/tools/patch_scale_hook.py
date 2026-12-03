import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def rd(p):
    return io.open(p, encoding='utf-8').read()


def wr(p, s):
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)


# ---------- 1) native hook ----------
c = os.path.join(own, 'src-jni', 'ds_scale_hook.c')
io.open(c, 'w', encoding='utf-8', newline='\n').write('''/* ds_scale_hook.c — hook asl_cJSON_GetObjectItem，覆盖 MapScaleConfig 视野值 */
#include <dlfcn.h>
#include <string.h>
#include <stdint.h>

static volatile int g_scaleValue = 0;   /* 0 = 不覆盖 */
static volatile int g_scaleHits = 0;
static int g_scaleInstalled = 0;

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

static int dsInstallScaleHook(void) {
    if (g_scaleInstalled) {
        return 1;
    }
    void *target = dlsym(RTLD_DEFAULT, "asl_cJSON_GetObjectItem");
    if (target == 0) {
        LOGW("scale hook: asl_cJSON_GetObjectItem not found");
        return 0;
    }
    g_scaleInstalled = installInlineHook(target, (void *) hookGetObjectItem, 7);
    LOGW("scale hook target=%p installed=%d", target, g_scaleInstalled);
    return g_scaleInstalled;
}

void dsSetMapScale(int v) {
    g_scaleValue = (v >= 5 && v <= 20) ? v : 0;
    LOGW("scale hook value=%d", g_scaleValue);
    if (g_scaleValue > 0) {
        dsInstallScaleHook();
    }
}

int dsScaleHookStats(void) {
    return g_scaleHits | (g_scaleInstalled << 24);
}

JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeSetMapScale(JNIEnv *env, jclass clazz, jint v) {
    (void) env;
    (void) clazz;
    dsSetMapScale((int) v);
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeScaleHookStats(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return (jint) dsScaleHookStats();
}
''')
print('ds_scale_hook.c written')

# include 进 dsheta.c
p = os.path.join(own, 'src-jni', 'dsheta.c')
s = rd(p)
if 'ds_scale_hook.c' not in s:
    s = s.replace('#include "ds_fill_hook.c"', '#include "ds_fill_hook.c"\n#include "ds_scale_hook.c"', 1)
    wr(p, s)
    print('dsheta.c include ok')

# ---------- 2) NativeBridge ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'NativeBridge.java')
s = rd(p)
if 'nativeSetMapScale' not in s:
    m = s.rfind('}')
    add = '''
    static void setMapScale(int v) {
        try {
            nativeSetMapScale(v);
        } catch (Throwable t) {
            Log.w(TAG, "nativeSetMapScale failed", t);
        }
    }

    static int scaleHookStats() {
        try {
            return nativeScaleHookStats();
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native void nativeSetMapScale(int v);

    private static native int nativeScaleHookStats();
'''
    s = s[:m] + add + s[m:]
    wr(p, s)
    print('NativeBridge ok')

# ---------- 3) EtaConfig.mapScale ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaConfig.java')
s = rd(p)
if 'int mapScale' not in s:
    s = s.replace('    static volatile int dpiInst = 0;',
                  '    static volatile int dpiInst = 0;\n'
                  '    static volatile int mapScale = 15;   /* 视野级别 5~20 */', 1)
    s = s.replace('        dpiInst = sp.getInt("dpiInst", 0);',
                  '        dpiInst = sp.getInt("dpiInst", 0);\n'
                  '        mapScale = sp.getInt("mapScale", 15);', 1)
    s = s.replace('                .putInt("dpiMain", dpiMain).putInt("dpiInst", dpiInst)',
                  '                .putInt("dpiMain", dpiMain).putInt("dpiInst", dpiInst)\n'
                  '                .putInt("mapScale", mapScale)', 1)
    s = s.replace('        dpiMain = 0;\n        dpiInst = 0;\n        save(c);',
                  '        dpiMain = 0;\n        dpiInst = 0;\n        mapScale = 15;\n        save(c);', 1)
    s = s.replace('    static synchronized void applyDpi(Context c, int main, int inst) {',
                  '    static synchronized void applyMapScale(Context c, int v) {\n'
                  '        mapScale = clampInt(v, 5, 20);\n'
                  '        save(c);\n'
                  '    }\n\n'
                  '    static synchronized void applyDpi(Context c, int main, int inst) {', 1)
    wr(p, s)
    print('EtaConfig mapScale ok')

# ---------- 4) EtaBootstrap：应用走 hook ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = rd(p)
old = '''            int mScale = intent.getIntExtra(EX_MAP_SCALE, -100);
            int mScaleMain = intent.getIntExtra(EX_MAP_SCALE_MAIN, -100);
            if (mScale != -100 || mScaleMain != -100) {
                writeMapScale(context, mScale, mScaleMain);
            }'''
new = '''            int mScale = intent.getIntExtra(EX_MAP_SCALE, -100);
            if (mScale != -100) {
                EtaConfig.applyMapScale(context, mScale);
                NativeBridge.setMapScale(EtaConfig.mapScale);
            }'''
assert old in s, 'bootstrap mscale block'
s = s.replace(old, new, 1)
s = s.replace('            i.putExtra(EX_MAP_SCALE, readMapScale(false));\n'
              '            i.putExtra(EX_MAP_SCALE_MAIN, readMapScale(true));',
              '            i.putExtra(EX_MAP_SCALE, EtaConfig.mapScale);', 1)
# onCreate 里尽早安装 hook
m = s.find('public boolean onCreate() {')
assert m > 0
seg_end = s.find('return true;', m)
assert seg_end > 0
s = s[:seg_end] + 'try {\n            NativeBridge.setMapScale(EtaConfig.mapScale);\n        } catch (Throwable ignore) {\n        }\n        ' + s[seg_end:]
wr(p, s)
print('EtaBootstrap hook ok')
