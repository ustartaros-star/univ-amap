import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

C_WATCH = '''static void scaleReinit(void) {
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
    if (g_scaleValue > 0) {
        scaleReinit();
    }
    while (1) {
        int v = readScaleFile();
        if (v >= 5 && v <= 20 && v != last) {
            last = v;
            g_scaleValue = v;
            LOGW("scale hook: file -> %d, reinit", v);
            scaleReinit();
        }
        usleep(500000);
    }
    return 0;
}

'''

JAVA_HELPER = '''
    /** 发 10116 小屏/全屏切换，促使 HMI 用新配置重建副屏。 */
    private static void postScreenRefresh(final android.content.Context ctx) {
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                sendExtScreen(ctx, 1);
            }
        }, 400L);
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                sendExtScreen(ctx, 2);
            }
        }, 1200L);
    }

    private static void sendExtScreen(android.content.Context ctx, int mode) {
        try {
            android.content.Intent i = new android.content.Intent(
                    "AUTONAVI_STANDARD_BROADCAST_RECV");
            i.setPackage("com.autonavi.amapauto");
            i.putExtra("KEY_TYPE", 10116);
            i.putExtra("EXTSCREEN_OPERATE_TYPE", 0);
            i.putExtra("EXTSCREEN_WINDOW_INFO", 1001);
            i.putExtra("EXTSCREEN_MODE_INFO", mode);
            ctx.sendBroadcast(i);
            android.util.Log.w(TAG, "extscreen mode=" + mode);
        } catch (Throwable t) {
            android.util.Log.w(TAG, "extscreen failed", t);
        }
    }

'''

# ---------- C ----------
p = os.path.join(own, 'src-jni', 'ds_scale_hook.c')
s = io.open(p, encoding='utf-8').read()
if 'scaleWatchThread' not in s:
    s = s.replace('static void *scaleHookThread(void *arg) {', C_WATCH + 'static void *scaleHookThread(void *arg) {', 1)
    s = s.replace('pthread_create(&th, 0, scaleHookThread, 0)', 'pthread_create(&th, 0, scaleWatchThread, 0)', 1)
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('C watcher ok')
else:
    print('C watcher exists')

# ---------- Java ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = io.open(p, encoding='utf-8').read()
old = '''                EtaConfig.applyMapScale(context, mScale);
                writeScaleFile(EtaConfig.mapScale);'''
new = '''                EtaConfig.applyMapScale(context, mScale);
                writeScaleFile(EtaConfig.mapScale);
                try {
                    NativeBridge.ensureLoaded();
                } catch (Throwable ignore) {
                }
                postScreenRefresh(context);'''
if old in s:
    s = s.replace(old, new, 1)
    print('apply hook ok')
if 'postScreenRefresh' not in s:
    idx = s.find('    private static void writeScaleFile(int v) {')
    assert idx > 0
    s = s[:idx] + JAVA_HELPER + s[idx:]
    print('java helper ok')
io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
