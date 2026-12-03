import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\src\com\dsheta\EtaBootstrap.java'
s = io.open(p, encoding='utf-8').read()

old = '''        if (!nav) {
            EtaOverlay.hide();
            NavCardOverlay.hide();
            SpeedLimitOverlay.hide();
            ServiceAreaOverlay.hide();
            LaneBarOverlay.clear();
            MAIN.removeCallbacks(HIDE_TASK);
            return;
        }
        lastDataAt = System.currentTimeMillis();'''
new = '''        if (!nav) {
            EtaOverlay.hide();
            NavCardOverlay.hide();
            SpeedLimitOverlay.hide();
            ServiceAreaOverlay.hide();
            /* 只有在“导航→非导航”切换时才清车道条；
               巡航态高德每秒都发非导航广播，不能每次都清（会把巡航车道条闪没）。 */
            if (navActive) {
                navActive = false;
                LaneBarOverlay.clear();
            }
            MAIN.removeCallbacks(HIDE_TASK);
            return;
        }
        navActive = true;
        lastDataAt = System.currentTimeMillis();'''
if old not in s:
    print('MISS nav block')
s = s.replace(old, new)

if 'private static boolean navActive;' not in s:
    s = s.replace('    private static volatile java.lang.ref.WeakReference<android.app.Activity> lastMapAct;',
                  '    private static volatile java.lang.ref.WeakReference<android.app.Activity> lastMapAct;\n    /** 上一次广播是否处于导航态（用于只在导航结束时清一次车道条） */\n    private static boolean navActive;')

io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('patched')
