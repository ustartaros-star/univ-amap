import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
S = os.path.join(own, 'src', 'com', 'dsheta')


def read(p):
    return io.open(p, encoding='utf-8', newline='').read()


def write(p, s):
    io.open(p, 'w', encoding='utf-8', newline='').write(s)


# ---------- SpeedLimitView：样式对齐主屏 + 路名省略 + 红圈动态隐藏 ----------
p = os.path.join(S, 'SpeedLimitView.java')
s = read(p)
s = s.replace('''    private void applySizes() {
        ring.setStrokeWidth(dp(3.2f * scale));
        pSpeed.setTextSize(dp(15f * scale));
        pRoad.setTextSize(dp(13f * scale));
    }''', '''    private void applySizes() {
        ring.setStrokeWidth(dp(2.6f * scale));
        pSpeed.setTextSize(dp(14f * scale));
        pRoad.setTextSize(dp(14f * scale));
    }''', 1)
s = s.replace('''    private float padH() {
        return dp(11f * scale);
    }

    private float padV() {
        return dp(7f * scale);
    }

    private float circleSize() {
        return dp(34f * scale);
    }

    private float gap() {
        return dp(9f * scale);
    }''', '''    private float padH() {
        return dp(9f * scale);
    }

    private float padV() {
        return dp(6f * scale);
    }

    private float circleSize() {
        return dp(25f * scale);
    }

    private float gap() {
        return dp(7f * scale);
    }

    /** 路名最大宽度（超出省略号，参考主屏不换行）。 */
    private float roadMaxWidth() {
        return dp(230f * scale);
    }''', 1)
# 路名省略：onMeasure/onDraw 用显示文本
s = s.replace('''        float textW = pRoad.measureText(road);''',
              '''        float textW = pRoad.measureText(displayRoad());''', 1)
s = s.replace('''        if (road.length() > 0) {
            float baseline = cy + pRoad.getTextSize() / 3f;
            canvas.drawText(road, x, baseline, pRoad);
        }''', '''        String dr = displayRoad();
        if (dr.length() > 0) {
            float baseline = cy + pRoad.getTextSize() / 3f;
            canvas.drawText(dr, x, baseline, pRoad);
        }''', 1)
# 插入 displayRoad 方法
anchor = '    @Override\n    protected void onMeasure(int wSpec, int hSpec) {'
add = '''    /** 超长路名做省略，避免无限变宽（主屏同样不换行）。 */
    private String displayRoad() {
        if (road.length() == 0) {
            return "";
        }
        float maxW = roadMaxWidth();
        if (pRoad.measureText(road) <= maxW) {
            return road;
        }
        return android.text.TextUtils.ellipsize(road, pRoad, maxW,
                android.text.TextUtils.TruncateAt.END).toString();
    }

''' + anchor
assert anchor in s
s = s.replace(anchor, add, 1)
write(p, s)
print('SpeedLimitView styled')

# ---------- SpeedLimitOverlay：中心点定位 ----------
p = os.path.join(S, 'SpeedLimitOverlay.java')
s = read(p)
s = s.replace('''            p.x = EtaConfig.limX;
            p.y = EtaConfig.limY;
            v.setScale(EtaConfig.limScale);''', '''            v.setScale(EtaConfig.limScale);''', 1)
s = s.replace('''            v.postDelayed(new Runnable() {
                @Override
                public void run() {
                    clampToDisplay();
                }
            }, 60L);''', '''            v.postDelayed(new Runnable() {
                @Override
                public void run() {
                    centerAndClamp();
                }
            }, 60L);''', 1)
# render 后也要居中
s = s.replace('''        v.postDelayed(new Runnable() {
            @Override
            public void run() {
                clampToDisplay();
            }
        }, 60L);''', '''        v.postDelayed(new Runnable() {
            @Override
            public void run() {
                centerAndClamp();
            }
        }, 60L);''', 1)
# 附着时初始位置先用中心点，随后 centerAndClamp 修正
s = s.replace('''            p.x = EtaConfig.limX;
            p.y = EtaConfig.limY;''', '''            p.x = 0;
            p.y = 0;''', 1)
# 替换 clampToDisplay 方法为 centerAndClamp
old_clamp_start = s.find('    private static void clampToDisplay() {')
old_clamp_end = s.find('    private static int clamp(int v, int lo, int hi) {')
assert old_clamp_start > 0 and old_clamp_end > old_clamp_start
new_clamp = '''    /**
     * 调参坐标以卡片「中心点」为参考：
     *   左上角 = 中心点 - (宽/高)/2，然后贴边钳制到可用区域。
     * 卡片宽度随内容（限速位数/路名长度）变化，所以每次刷新都重新计算。
     */
    private static void centerAndClamp() {
        try {
            SpeedLimitView v = view;
            WindowManager w = wm;
            WindowManager.LayoutParams p = lp;
            if (v == null || w == null || p == null) {
                return;
            }
            int dw = display != null ? display.getWidth() : 1920;
            int dh = display != null ? display.getHeight() : 720;
            int usableH = Math.max(1, dh - EtaOverlay.TRIM_BOTTOM_PX);
            int cw = v.getWidth();
            int ch = v.getHeight();
            if (cw <= 0 || ch <= 0) {
                return;
            }
            int nx = EtaConfig.limX - cw / 2;
            int ny = EtaConfig.limY - ch / 2;
            nx = clamp(nx, 0, Math.max(0, dw - cw));
            ny = clamp(ny, 0, Math.max(0, usableH - ch));
            if (nx != p.x || ny != p.y) {
                p.x = nx;
                p.y = ny;
                try {
                    w.updateViewLayout(v, p);
                } catch (Throwable t) {
                    Log.w(TAG, "speed limit center update failed", t);
                }
            }
        } catch (Throwable ignore) {
        }
    }

'''
s = s[:old_clamp_start] + new_clamp + s[old_clamp_end:]
write(p, s)
print('SpeedLimitOverlay center-based positioning')

# ---------- EtaConfig：默认改为中心点 ----------
p = os.path.join(S, 'EtaConfig.java')
s = read(p)
s = s.replace('    static final int DEF_LIM_X = 760;\n    static final int DEF_LIM_Y = 500;',
              '    // 限速卡默认中心点：底部居中（参考交接包"车标下方"位置，约 0.78 屏高）\n'
              '    static final int DEF_LIM_X = 960;\n    static final int DEF_LIM_Y = 520;', 1)
write(p, s)
print('EtaConfig default center updated')
