import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\src\com\dsheta\LaneBarOverlay.java'
s = io.open(p, encoding='utf-8', errors='replace').read()

# ---- replace update() show block ----
start = s.index('            if (need) {')
end = s.index('            if (!need) {')
new_block = '''            if (need) {
                if (!navi) {
                    /* 巡航态：直接把主屏的 hh 面板显示到副屏（位置/缩放/透明度沿用配置） */
                    useHh = true;
                    if (barView != null) {
                        barView.setVisibility(View.GONE);
                    }
                    laneView.setVisibility(View.VISIBLE);
                    applyBackground();
                } else {
                    /* 导航态：用自绘车道条 */
                    useHh = false;
                    recolorLaneArrows();
                    java.util.List<android.graphics.Bitmap> sprites = collectLaneSprites();
                    if (sprites.isEmpty()) {
                        hideView();
                        return;
                    }
                    laneView.setVisibility(View.GONE);
                    laneView.measure(
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                    int bw = laneView.getMeasuredWidth();
                    int bh = laneView.getMeasuredHeight();
                    if (bw <= 0 || bh <= 0) {
                        bw = 360;
                        bh = 115;
                    }
                    if (barView != null) {
                        barView.setBgColor(EtaConfig.laneBg != 0 ? EtaConfig.laneBg : 0xFF1E63D8);
                        barView.setLanes(sprites, bw, bh);
                        barView.setVisibility(View.VISIBLE);
                    }
                }
            }
'''
s = s[:start] + new_block + s[end:]

# ---- replace SIZE_LOG runnable ----
i = s.index('private static final Runnable SIZE_LOG')
j = s.index('};', i)
new_log = '''private static final Runnable SIZE_LOG = new Runnable() {
        @Override
        public void run() {
            try {
                View tv = useHh ? laneView : barView;
                if (tv != null) {
                    int[] pos = clampPosition(BASE_SCALE * EtaConfig.laneScale);
                    tv.setX(pos[0]);
                    tv.setY(pos[1]);
                    Log.w(TAG, "lane size=" + tv.getWidth() + "x" + tv.getHeight()
                            + " vis=" + tv.getVisibility()
                            + " x=" + tv.getX() + " y=" + tv.getY()
                            + " scale=" + tv.getScaleX()
                            + " hh=" + useHh);
                }
            } catch (Throwable ignore) {
            }
        }
    '''
s = s[:i] + new_log + s[j:]

io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('patched both')
