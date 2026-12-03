import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
S = os.path.join(own, 'src', 'com', 'dsheta')


def read(p):
    return io.open(p, encoding='utf-8', newline='').read()


def write(p, s):
    io.open(p, 'w', encoding='utf-8', newline='').write(s)


def cut(s, block, name):
    if block not in s:
        print('WARN anchor missing:', name)
        return s
    return s.replace(block, '', 1)


# ---------- EtaConfig ----------
p = os.path.join(S, 'EtaConfig.java')
s = read(p)
s = cut(s, '''
    // \u8def\u53e3\u653e\u5927\u56fe\uff08\u793a\u4f8b\u5757\uff09\u9ed8\u8ba4\uff1a\u4e0e\u526f\u5c4f MapConfig \u7684 CrossView \u51e0\u4f55\u4e00\u81f4
    static final int DEF_JCT_X = 1436;
    static final int DEF_JCT_Y = 213;
    static final float DEF_JCT_SCALE = 1f;
    static final boolean DEF_JCT_DEMO = false;''', 'jct defaults')
s = cut(s, '''
    static volatile int jctX = DEF_JCT_X;
    static volatile int jctY = DEF_JCT_Y;
    static volatile float jctScale = DEF_JCT_SCALE;
    static volatile boolean jctDemo = DEF_JCT_DEMO;''', 'jct fields')
s = cut(s, '''
            jctX = sp.getInt("jctX", DEF_JCT_X);
            jctY = sp.getInt("jctY", DEF_JCT_Y);
            jctScale = sp.getFloat("jctScale", DEF_JCT_SCALE);
            jctDemo = sp.getBoolean("jctDemo", DEF_JCT_DEMO);''', 'jct load')
s = cut(s, '''
                    .putInt("jctX", jctX).putInt("jctY", jctY)
                    .putFloat("jctScale", jctScale).putBoolean("jctDemo", jctDemo)''', 'jct save')
s = cut(s, '''
        jctX = DEF_JCT_X;
        jctY = DEF_JCT_Y;
        jctScale = DEF_JCT_SCALE;
        jctDemo = DEF_JCT_DEMO;''', 'jct reset')
write(p, s)
print('EtaConfig cleaned')

# ---------- EtaBootstrap ----------
p = os.path.join(S, 'EtaBootstrap.java')
s = read(p)
s = cut(s, '''
    static final String EX_JCT_X = "jctX";
    static final String EX_JCT_Y = "jctY";
    static final String EX_JCT_SCALE = "jctScale";
    static final String EX_JCT_DEMO = "jctDemo";''', 'jct consts')
s = cut(s, '''
                JctDemoOverlay.refresh(ctx);''', 'jct refresh on create')
s = cut(s, '''
            EtaConfig.jctX = intent.getIntExtra(EX_JCT_X, EtaConfig.jctX);
            EtaConfig.jctY = intent.getIntExtra(EX_JCT_Y, EtaConfig.jctY);
            EtaConfig.jctScale = intent.getFloatExtra(EX_JCT_SCALE, EtaConfig.jctScale);
            EtaConfig.jctDemo = intent.getBooleanExtra(EX_JCT_DEMO, EtaConfig.jctDemo);
            EtaConfig.save(context);
            JctDemoOverlay.refresh(context);
            applyJctToEngine();''', 'jct apply block')
s = cut(s, '''
            JctDemoOverlay.refresh(context);
            applyJctToEngine();''', 'jct reset block')
s = cut(s, '''
            i.putExtra(EX_JCT_X, EtaConfig.jctX);
            i.putExtra(EX_JCT_Y, EtaConfig.jctY);
            i.putExtra(EX_JCT_SCALE, EtaConfig.jctScale);
            i.putExtra(EX_JCT_DEMO, EtaConfig.jctDemo);''', 'jct state')
# applyJctToEngine 方法块
start = s.find('    private static volatile long lastJctApplyAt = 0L;')
end = s.find('    private static String formatDistance(int m) {')
if start > 0 and end > start:
    s = s[:start] + s[end:]
else:
    print('WARN applyJct block not removed', start, end)
write(p, s)
print('EtaBootstrap cleaned')

# ---------- tuner ----------
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = read(p)
s = cut(s, '''
    private static final String CMP_JCT = "\u8def\u53e3\u653e\u5927\u56fe";''', 'jct cmp const')
s = s.replace('    private static final String[] CMP_NAMES = {"ETA", "\u5bfc\u822a\u5361", "\u8f66\u9053\u6307\u5f15", "\u8def\u53e3\u653e\u5927\u56fe"};',
              '    private static final String[] CMP_NAMES = {"ETA", "\u5bfc\u822a\u5361", "\u8f66\u9053\u6307\u5f15"};', 1)
s = s.replace('    private static final boolean[] CMP_ENABLED = {true, true, false, true};',
              '    private static final boolean[] CMP_ENABLED = {true, true, false};', 1)
s = cut(s, '''
    private int jctX = 1436, jctY = 213;
    private float jctScale = 1f;
    private boolean jctDemo = false;''', 'jct tuner fields')
s = cut(s, '''
            jctX = intent.getIntExtra("jctX", jctX);
            jctY = intent.getIntExtra("jctY", jctY);
            jctScale = intent.getFloatExtra("jctScale", jctScale);
            jctDemo = intent.getBooleanExtra("jctDemo", jctDemo);''', 'jct tuner state recv')
s = cut(s, '''
        if (CMP_JCT.equals(selected)) {
            buildJctContent();
            return;
        }
''', 'jct branch')
# buildJctContent 方法块（从注释到 groupBox 前）
start = s.find('    /** \u8def\u53e3\u653e\u5927\u56fe\u9762\u677f')
end = s.find('    private LinearLayout groupBox(String title) {')
if start > 0 and end > start:
    s = s[:start] + s[end:]
else:
    print('WARN buildJctContent block not removed', start, end)
s = cut(s, '''
        if (CMP_JCT.equals(selected)) {
            jctX = x;
            jctY = y;
            jctScale = s;
            return;
        }
''', 'jct capture')
s = cut(s, '''
        if (CMP_JCT.equals(selected)) {
            x = jctX;
            y = jctY;
            s = jctScale;
            a = 255;
            fg = 0xFFFFFFFF;
            bg = 0xFF000000;
        } else if (CMP_NAV.equals(selected)) {''', 'jct refresh')
# 上面的 cut 会把 else if 也删掉，改回补回 else if
if 'else if (CMP_NAV.equals(selected)) {\n            x = navX;' not in s:
    s = s.replace('''        int x;
        int y;
        float sc;''', '''        int x;
        int y;
        float sc;''', 1)
# 恢复 refreshSliders 分支：确保存在 else if (CMP_NAV...)
if 'if (CMP_NAV.equals(selected)) {\n            x = navX;' in s and 'else if (CMP_NAV.equals(selected)) {\n            x = navX;' not in s:
    s = s.replace('        if (CMP_NAV.equals(selected)) {\n            x = navX;',
                  '        if (CMP_NAV.equals(selected)) {\n            x = navX;', 1)
s = cut(s, '''
                i.putExtra("jctX", jctX);
                i.putExtra("jctY", jctY);
                i.putExtra("jctScale", jctScale);
                i.putExtra("jctDemo", jctDemo);''', 'jct send')
write(p, s)
print('tuner cleaned')
