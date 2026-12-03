import io

# 1) LaneBarOverlay: add cruise hide signal
p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\src\com\dsheta\LaneBarOverlay.java'
s = io.open(p, encoding='utf-8', errors='replace').read()
if 'onCruiseHideSignal' not in s:
    anchor = '''    /** 收到“真正隐藏”信号（hide scene=0）后延迟 2.5s 隐藏；期间若有新的车道数据则取消。 */'''
    add = '''    /** 巡航隐藏回调：同样延迟 3s 再隐藏，期间有新的车道数据就取消（防抖动/防残留）。 */
    static void onCruiseHideSignal() {
        MAIN.removeCallbacks(HIDE_SOON);
        MAIN.postDelayed(HIDE_SOON, 3000L);
    }

''' + anchor
    s = s.replace(anchor, add, 1)
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('overlay patched')

# 2) LaneBridge: cruise hide -> signal
p2 = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\src\com\dsheta\LaneBridge.java'
s2 = io.open(p2, encoding='utf-8').read()
old = '''    public static void onHide() {
        try {
            Log.w(TAG, "lane hide cb (cruise, ignored)");
        } catch (Throwable ignore) {
        }
    }'''
new = '''    public static void onHide() {
        try {
            Log.w(TAG, "lane hide cb (cruise)");
            LaneBarOverlay.onCruiseHideSignal();
        } catch (Throwable ignore) {
        }
    }'''
if old not in s2:
    print('MISS bridge onHide')
s2 = s2.replace(old, new)
io.open(p2, 'w', encoding='utf-8', newline='').write(s2)
print('bridge patched')
