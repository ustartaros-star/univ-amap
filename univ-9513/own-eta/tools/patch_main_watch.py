import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\src\com\dsheta\LaneBarOverlay.java'
s = io.open(p, encoding='utf-8', errors='replace').read()

if 'MAIN_WATCH' not in s:
    anchor = '    private static void hideView() {'
    watch = '''    /** 每 500ms 检查主屏车道条是否还可见；主屏隐藏就跟着隐藏（硬信号）。 */
    private static final Runnable MAIN_WATCH = new Runnable() {
        @Override
        public void run() {
            if (!MainLaneRef.visible()) {
                hideView();
                return;
            }
            MAIN.postDelayed(this, 500L);
        }
    };

    private static void startMainWatch() {
        MAIN.removeCallbacks(MAIN_WATCH);
        MAIN.postDelayed(MAIN_WATCH, 500L);
    }

''' + anchor
    s = s.replace(anchor, watch, 1)

# 在 update() 里 applyStyle() 之后启动看守
old = '''            applyStyle();
            if (barView != null) {
                barView.requestLayout();
            }'''
new = '''            applyStyle();
            startMainWatch();
            if (barView != null) {
                barView.requestLayout();
            }'''
if old not in s:
    print('MISS applyStyle call')
s = s.replace(old, new, 1)

io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('watchdog added', 'MAIN_WATCH' in s)
