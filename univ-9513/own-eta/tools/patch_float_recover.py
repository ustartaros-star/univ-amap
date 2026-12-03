import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# ---------- 1) Java 助手：记录最近 MainMapActivity + 恢复 SurfaceView ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = io.open(p, encoding='utf-8').read()
if 'captureFloatSurfaces' not in s:
    add = '''
    /** 记录最近的 MainMapActivity（供悬浮地图插件恢复 SurfaceView 用）。 */
    private static volatile java.lang.ref.WeakReference<android.app.Activity> lastMapAct;

    public static void noteMapActivity(android.app.Activity a) {
        try {
            if (a != null) {
                lastMapAct = new java.lang.ref.WeakReference<>(a);
            }
        } catch (Throwable ignore) {
        }
    }

    /**
     * 悬浮地图插件 showMap 前调用：从最近一次 MainMapActivity 重新抓取 map/ui SurfaceView
     * 并写回插件单例（反射），修复“SurfaceView 被清空后 showmap 永远失败”的问题。
     */
    public static boolean captureFloatSurfaces() {
        try {
            java.lang.ref.WeakReference<android.app.Activity> ref = lastMapAct;
            android.app.Activity a = ref != null ? ref.get() : null;
            if (a == null) {
                return false;
            }
            android.view.View m = a.findViewById(idMapSurface(a));
            android.view.View u = a.findViewById(idUiSurface(a));
            if (m == null || u == null) {
                return false;
            }
            Class<?> amv = Class.forName("com.autonavi.amapauto.plugin_float.AMapViewManage");
            Object inst = amv.getMethod("getInstance").invoke(null);
            amv.getMethod("setMapSurfaceView", android.view.SurfaceView.class).invoke(inst, m);
            amv.getMethod("setUiSurfaceView", android.view.SurfaceView.class).invoke(inst, u);
            android.view.ViewParent parent = m.getParent();
            amv.getMethod("setRootView", android.view.ViewGroup.class)
                    .invoke(inst, parent instanceof android.view.ViewGroup
                            ? (android.view.ViewGroup) parent : null);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
'''
    idx = s.find('    /** 供 base 层 smali 调用：资源 id 名称回退')
    assert idx > 0
    s = s[:idx] + add + '\n' + s[idx:]
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('java capture helper added')

# ---------- 2) LifecycleCallbacks.onActivityResumed 记录 activity ----------
p = os.path.join(own, 'work', 'feiping', 'smali', 'com', 'autonavi', 'amapauto',
                 'plugin_float', 'LifecycleCallbacks.smali')
s = io.open(p, encoding='utf-8', errors='replace').read()
if 'noteMapActivity' not in s:
    m = re.search(r'(\.method public onActivityResumed\(Landroid/app/Activity;Landroid/os/Bundle;\)V\r?\n\s*\.locals \d+\r?\n)', s)
    assert m, 'onActivityResumed head'
    s = s.replace(m.group(1), m.group(1) + '\n    invoke-static {p1}, Lcom/dsheta/EtaBootstrap;->noteMapActivity(Landroid/app/Activity;)V\n', 1)
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('noteMapActivity injected')

# ---------- 3) showMap 前先尝试恢复 SurfaceView ----------
p = os.path.join(own, 'work', 'feiping', 'smali', 'com', 'autonavi', 'amapauto',
                 'plugin_float', 'FloatWindowsManage.smali')
s = io.open(p, encoding='utf-8', errors='replace').read()
if 'captureFloatSurfaces' not in s:
    i = s.find('.method public showMap()V')
    j = s.find('.end method', i)
    body = s[i:j]
    # 在第一次取 mapSurfaceView 之前插入恢复调用
    pat = re.compile(r'(\n\s*invoke-static \{\}, Lcom/autonavi/amapauto/plugin_float/AMapViewManage;->getInstance\(\)[^\n]*\n\s*move-result-object v\d+\n\s*invoke-virtual \{v\d+\}, Lcom/autonavi/amapauto/plugin_float/AMapViewManage;->getMapSurfaceView)')
    m = pat.search(body)
    assert m, 'showMap surface getter'
    inject = '\n    invoke-static {}, Lcom/dsheta/EtaBootstrap;->captureFloatSurfaces()Z\n\n    pop\n'
    body = body[:m.start(1)] + inject + body[m.start(1):]
    s = s[:i] + body + s[j:]
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('showMap recovery injected')
