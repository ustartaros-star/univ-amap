import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# ---------- 1) C: 去掉 hot reinit（会黑屏），只装钩子 ----------
p = os.path.join(own, 'src-jni', 'ds_scale_hook.c')
s = io.open(p, encoding='utf-8').read()
s = s.replace('    if (g_scaleValue > 0) {\n        scaleReinit();\n    }\n', '', 1)
s = s.replace('            LOGW("scale hook: file -> %d, reinit", v);\n            scaleReinit();',
              '            LOGW("scale hook: file -> %d (restart required)", v);')
io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
print('C reinit disabled')

# ---------- 2) Java: Context 重载 + apply 走自动重启 ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = io.open(p, encoding='utf-8').read()

if 'loadNativeForReal(android.content.Context' not in s:
    old_fn = '''    static void loadNativeForReal() {
        if (nativeForcedLoaded) {
            return;
        }
        try {
            String dir = GuideBridge.appCtx.getApplicationInfo().nativeLibraryDir;
            String path = dir + "/libdsheta.so";
            System.load(path);
            nativeForcedLoaded = true;
            Log.w(TAG, "System.load ok: " + path);
        } catch (Throwable t) {
            Log.w(TAG, "System.load failed", t);
        }
    }'''
    new_fn = '''    static void loadNativeForReal() {
        android.content.Context c = GuideBridge.appCtx;
        if (c == null) {
            try {
                c = android.app.ActivityThread.currentApplication();
            } catch (Throwable ignore) {
            }
        }
        loadNativeForReal(c);
    }

    /** 供 base 层 smali（Application.onCreate）调用：尽早加载 so，让视野钩子先于配置解析生效。 */
    public static void loadNativeForReal(android.content.Context c) {
        if (nativeForcedLoaded) {
            return;
        }
        try {
            String dir = c.getApplicationInfo().nativeLibraryDir;
            String path = dir + "/libdsheta.so";
            System.load(path);
            nativeForcedLoaded = true;
            Log.w(TAG, "System.load ok: " + path);
        } catch (Throwable t) {
            Log.w(TAG, "System.load failed", t);
        }
    }'''
    assert old_fn in s, 'loadNativeForReal body'
    s = s.replace(old_fn, new_fn, 1)
    print('Java context overload ok')

old = '''                writeScaleFile(EtaConfig.mapScale);
                loadNativeForReal();
                postScreenRefresh(context);'''
new = '''                writeScaleFile(EtaConfig.mapScale);
                try {
                    android.content.Intent ri = new android.content.Intent(CTRL_ACTION);
                    ri.setPackage(context.getPackageName());
                    ri.putExtra("CMD", "restart");
                    context.sendBroadcast(ri);
                } catch (Throwable ignore) {
                }'''
if old in s:
    s = s.replace(old, new, 1)
    print('apply -> restart broadcast')

io.open(p, 'w', encoding='utf-8', newline='\n').write(s)

# 3) restart CMD 处理
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = io.open(p, encoding='utf-8').read()
if 'CMD.equals("restart")' not in s and '"restart".equals(cmd)' not in s:
    anchor = '        if (CMD_APPLY.equals(cmd) || CMD_RESET.equals(cmd) || CMD_QUERY.equals(cmd)) {'
    idx = s.find(anchor)
    assert idx > 0
    s = s[:idx] + '''        if ("restart".equals(cmd)) {
            requestRestart(context);
            return;
        }

''' + s[idx:]
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('restart cmd ok')

# ---------- 4) smali: Application.onCreate 注入 loadNativeForReal(Context) ----------
p = os.path.join(own, 'work', 'feiping', 'smali', 'com', 'autonavi', 'amapauto',
                 'app', 'MapApplicationProxy.smali')
s = io.open(p, encoding='utf-8', errors='replace').read()
s = s.replace('invoke-static {}, Lcom/dsheta/EtaBootstrap;->ensureLoaded()V',
              'invoke-static {p0}, Lcom/dsheta/EtaBootstrap;->loadNativeForReal(Landroid/content/Context;)V')
if 'loadNativeForReal' not in s:
    m = re.search(r'\.method public onCreate\(\)V\n(\s*\.locals \d+\n)', s)
    assert m, 'onCreate head'
    s = s.replace(m.group(0), m.group(0) +
                  '\n    invoke-static {p0}, Lcom/dsheta/EtaBootstrap;->loadNativeForReal(Landroid/content/Context;)V\n', 1)
io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
print('smali app onCreate inject ok')
