import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\src\com\dsheta\LaneBarOverlay.java'
s = io.open(p, encoding='utf-8').read()

# 1) field
if 'private static boolean useHh;' not in s:
    s = s.replace('    private static LaneBarView barView;',
                  '    private static LaneBarView barView;\n    /** 巡航态直接用 hh 原面板（等同复制主屏车道条）；导航态用自绘。 */\n    private static boolean useHh;')

# 2) update: show path
old = '''            if (need) {
                recolorLaneArrows();
                java.util.List<android.graphics.Bitmap> sprites = collectLaneSprites();
                if (sprites.isEmpty()) {
                    hideView();
                    return;
                }
                /* hh 只是“箭头工厂”，不显示它自己的面板（t() 内部会把自身设为 VISIBLE） */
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
            }'''
new = '''            if (need) {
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
                    /* hh 只当箭头工厂，不显示它自己的面板 */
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
            }'''
if old not in s:
    print('MISS update show block')
s = s.replace(old, new)

# 3) applyStyle target
old2 = '''    private static void applyStyle() {
        View target = barView != null ? barView : laneView;
        if (target == null) {
            return;
        }'''
new2 = '''    private static void applyStyle() {
        View target = useHh ? laneView : (barView != null ? barView : laneView);
        if (target == null) {
            return;
        }'''
if old2 not in s:
    print('MISS applyStyle')
s = s.replace(old2, new2)

# 4) clampPosition target
old3 = '''    private static int[] clampPosition(float scale) {
        View target = barView != null ? barView : laneView;'''
new3 = '''    private static int[] clampPosition(float scale) {
        View target = useHh ? laneView : (barView != null ? barView : laneView);'''
if old3 not in s:
    print('MISS clamp')
s = s.replace(old3, new3)

# 5) SIZE_LOG target
old4 = '''                if (barView != null) {
                    /* 布局完成后按真实尺寸再钳制一次，避免首次尺寸未知或车道数变化后越界 */
                    int[] pos = clampPosition(BASE_SCALE * EtaConfig.laneScale);
                    barView.setX(pos[0]);
                    barView.setY(pos[1]);
                    Log.w(TAG, "lane size=" + barView.getWidth() + "x" + barView.getHeight()
                            + " vis=" + barView.getVisibility()
                            + " x=" + barView.getX() + " y=" + barView.getY()
                            + " scale=" + barView.getScaleX()
                            + " lanes=" + barView.laneCount());
                }'''
new4 = '''                View tv = useHh ? laneView : barView;
                if (tv != null) {
                    int[] pos = clampPosition(BASE_SCALE * EtaConfig.laneScale);
                    tv.setX(pos[0]);
                    tv.setY(pos[1]);
                    Log.w(TAG, "lane size=" + tv.getWidth() + "x" + tv.getHeight()
                            + " vis=" + tv.getVisibility()
                            + " x=" + tv.getX() + " y=" + tv.getY()
                            + " scale=" + tv.getScaleX()
                            + " hh=" + useHh);
                }'''
if old4 not in s:
    print('MISS sizelog')
s = s.replace(old4, new4)

io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('patched')
