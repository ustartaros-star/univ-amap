import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
S = os.path.join(own, 'src', 'com', 'dsheta')


def read(p):
    return io.open(p, encoding='utf-8', newline='').read()


def write(p, s):
    io.open(p, 'w', encoding='utf-8', newline='').write(s)


# ---------- EtaConfig ----------
p = os.path.join(S, 'EtaConfig.java')
s = read(p)

anchor = '''    static final int DEF_LIM_X = 960;
    static final int DEF_LIM_Y = 520;
    static final float DEF_LIM_SCALE = 1f;'''
add = '''    static final int DEF_LIM_X = 960;
    static final int DEF_LIM_Y = 520;
    static final float DEF_LIM_SCALE = 1f;
    static final int DEF_LIM_ALPHA = 255;
    static final int DEF_LIM_FG = 0xFFFFFFFF;
    static final int DEF_LIM_BG = 0xFF0C0C10;'''
assert anchor in s
s = s.replace(anchor, add, 1)

anchor = '''    static volatile int limX = DEF_LIM_X;
    static volatile int limY = DEF_LIM_Y;
    static volatile float limScale = DEF_LIM_SCALE;'''
add = anchor + '''
    static volatile int limAlpha = DEF_LIM_ALPHA;
    static volatile int limFgColor = DEF_LIM_FG;
    static volatile int limBgColor = DEF_LIM_BG;'''
assert anchor in s
s = s.replace(anchor, add, 1)

anchor = '''            limScale = sp.getFloat("limScale", DEF_LIM_SCALE);'''
add = anchor + '''
            limAlpha = sp.getInt("limAlpha", DEF_LIM_ALPHA);
            limFgColor = sp.getInt("limFg", DEF_LIM_FG);
            limBgColor = sp.getInt("limBg", DEF_LIM_BG);'''
assert anchor in s
s = s.replace(anchor, add, 1)

anchor = '''                    .putFloat("limScale", limScale)'''
add = '''                    .putFloat("limScale", limScale)
                    .putInt("limAlpha", limAlpha)
                    .putInt("limFg", limFgColor)
                    .putInt("limBg", limBgColor)'''
assert anchor in s
s = s.replace(anchor, add, 1)

anchor = '''    /** \u9650\u901f\u9053\u8def\u5361\u8c03\u53c2\u3002 */
    static synchronized void applyLim(Context c, int x, int y, float sc) {
        limX = clampInt(x, 0, 4000);
        limY = clampInt(y, 0, 2000);
        limScale = clampFloat(sc, 0.4f, 3.0f);
        save(c);
    }'''
add = '''    /** \u9650\u901f\u9053\u8def\u5361\u8c03\u53c2\uff08\u4f4d\u7f6e\u4e2d\u5fc3\u70b9 + \u900f\u660e\u5ea6/\u524d\u666f\u8272/\u80cc\u666f\u8272\uff09\u3002 */
    static synchronized void applyLim(Context c, int x, int y, float sc,
                                      int a, int fg, int bg) {
        limX = clampInt(x, 0, 4000);
        limY = clampInt(y, 0, 2000);
        limScale = clampFloat(sc, 0.4f, 3.0f);
        limAlpha = clampInt(a, 0, 255);
        limFgColor = 0xFF000000 | (fg & 0x00FFFFFF);
        limBgColor = 0xFF000000 | (bg & 0x00FFFFFF);
        save(c);
    }'''
assert anchor in s
s = s.replace(anchor, add, 1)

anchor = '''        limScale = DEF_LIM_SCALE;
        save(c);'''
add = '''        limScale = DEF_LIM_SCALE;
        limAlpha = DEF_LIM_ALPHA;
        limFgColor = DEF_LIM_FG;
        limBgColor = DEF_LIM_BG;
        save(c);'''
assert anchor in s
s = s.replace(anchor, add, 1)
write(p, s)
print('EtaConfig lim colors added')

# ---------- SpeedLimitView ----------
p = os.path.join(S, 'SpeedLimitView.java')
s = read(p)
anchor = '''    private int speed = 0;
    private String road = "";
    private float scale = 1f;'''
add = '''    private int speed = 0;
    private String road = "";
    private float scale = 1f;
    private int fgColor = Color.WHITE;
    private int bgColor = Color.argb(255, 12, 12, 16);'''
assert anchor in s
s = s.replace(anchor, add, 1)
s = s.replace('        bg.setColor(Color.argb(210, 12, 12, 16));',
              '        bg.setColor(bgColor);', 1)
s = s.replace('        pRoad.setColor(Color.WHITE);', '        pRoad.setColor(fgColor);', 1)
# setColors（红圈颜色固定不变，只有路名文字跟随前景色）
anchor = '''    void setData(int speedLimit, String roadName) {'''
add = '''    /** \u8c03\u53c2\uff1a\u524d\u666f\u8272\u53ea\u4f5c\u7528\u4e8e\u8def\u540d\u6587\u5b57\uff1b\u9650\u901f\u7ea2\u5708\u989c\u8272\u56fa\u5b9a\u4e0d\u53d8\u3002 */
    void setColors(int fg, int bgValue) {
        if (fg == fgColor && bgValue == bgColor) {
            return;
        }
        fgColor = fg;
        bgColor = bgValue;
        pRoad.setColor(fg);
        bg.setColor(bgValue);
        invalidate();
    }

''' + anchor
assert anchor in s
s = s.replace(anchor, add, 1)
write(p, s)
print('SpeedLimitView colors added')

# ---------- SpeedLimitOverlay ----------
p = os.path.join(S, 'SpeedLimitOverlay.java')
s = read(p)
anchor = '''            v.setScale(EtaConfig.limScale);
            try {'''
add = '''            v.setScale(EtaConfig.limScale);
            v.setAlpha(EtaConfig.limAlpha / 255f);
            v.setColors(EtaConfig.limFgColor, EtaConfig.limBgColor);
            try {'''
assert anchor in s
s = s.replace(anchor, add, 1)
# 附着时应用
anchor = '''            SpeedLimitView v = new SpeedLimitView(displayCtx);
            v.setScale(EtaConfig.limScale);'''
add = '''            SpeedLimitView v = new SpeedLimitView(displayCtx);
            v.setScale(EtaConfig.limScale);
            v.setAlpha(EtaConfig.limAlpha / 255f);
            v.setColors(EtaConfig.limFgColor, EtaConfig.limBgColor);'''
assert anchor in s
s = s.replace(anchor, add, 1)
write(p, s)
print('SpeedLimitOverlay colors applied')

# ---------- EtaBootstrap ----------
p = os.path.join(S, 'EtaBootstrap.java')
s = read(p)
anchor = '''    static final String EX_LIM_SCALE = "limScale";'''
add = anchor + '''
    static final String EX_LIM_ALPHA = "limAlpha";
    static final String EX_LIM_FG = "limFg";
    static final String EX_LIM_BG = "limBg";'''
assert anchor in s
s = s.replace(anchor, add, 1)

anchor = '''            float lsc = intent.getFloatExtra(EX_LIM_SCALE, EtaConfig.limScale);
            EtaConfig.applyLim(context, lx, ly, lsc);'''
add = '''            float lsc = intent.getFloatExtra(EX_LIM_SCALE, EtaConfig.limScale);
            int lA = intent.getIntExtra(EX_LIM_ALPHA, EtaConfig.limAlpha);
            int lFg = intent.getIntExtra(EX_LIM_FG, EtaConfig.limFgColor);
            int lBg = intent.getIntExtra(EX_LIM_BG, EtaConfig.limBgColor);
            EtaConfig.applyLim(context, lx, ly, lsc, lA, lFg, lBg);'''
assert anchor in s
s = s.replace(anchor, add, 1)

anchor = '''            i.putExtra(EX_LIM_SCALE, EtaConfig.limScale);'''
add = anchor + '''
            i.putExtra(EX_LIM_ALPHA, EtaConfig.limAlpha);
            i.putExtra(EX_LIM_FG, EtaConfig.limFgColor);
            i.putExtra(EX_LIM_BG, EtaConfig.limBgColor);'''
assert anchor in s
s = s.replace(anchor, add, 1)
write(p, s)
print('EtaBootstrap lim colors wired')
