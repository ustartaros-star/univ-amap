import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def rd(p):
    return io.open(p, encoding='utf-8').read()


def wr(p, s):
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)


# ---------- 1) SpeedLimitView 动态红圈 ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'SpeedLimitView.java')
s = rd(p)
old = '''    private float circleSize() {
        return dp(25f * scale);
    }'''
new = '''    private float circleSize() {
        float base = dp(25f * scale);
        if (speed <= 0) {
            return base;
        }
        pSpeed.setTextSize(dp(15f * scale));
        float tw = pSpeed.measureText(String.valueOf(speed));
        float need = tw + dp(11f * scale);   // 数字越宽，圈越大（三位数不挤）
        return Math.max(base, need);
    }'''
assert old in s
s = s.replace(old, new, 1)
old2 = '''        float maxW = d * 0.73f;'''
new2 = '''        float maxW = d * 0.82f;'''
s = s.replace(old2, new2, 1)
wr(p, s)
print('speed circle ok')

# ---------- 2) EtaView 去掉"预计"和距离小数 ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaView.java')
s = rd(p)
s = s.replace('''        if (m >= 1000) {
            return String.format(Locale.US, "%.1f公里", m / 1000.0);
        }
        return m + "米";''', '''        if (m >= 1000) {
            return Math.round(m / 1000.0) + "公里";
        }
        return m + "米";''', 1)
old = '''        if (s.startsWith("预计")) {
            if (s.indexOf('到') < 0) {
                s = s + "到达";
            }
            return s;
        }
        if (s.indexOf('到') >= 0) {
            return "预计" + s;
        }
        return "预计" + s + "到达";'''
new = '''        if (s.startsWith("预计")) {
            s = s.substring(2);
        }
        if (s.indexOf('到') < 0) {
            s = s + "到达";
        }
        return s;'''
assert old in s
s = s.replace(old, new, 1)
wr(p, s)
print('eta text ok')

# ---------- 3) EtaConfig: etaShow/navShow ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaConfig.java')
s = rd(p)
if 'etaShow' not in s:
    s = s.replace('    static volatile int srvAlpha = 255;',
                  '    static volatile int srvAlpha = 255;\n'
                  '    static volatile boolean etaShow = true;\n'
                  '    static volatile boolean navShow = true;', 1)
    s = s.replace('        srvShow = sp.getBoolean("srvShow", true);',
                  '        srvShow = sp.getBoolean("srvShow", true);\n'
                  '        etaShow = sp.getBoolean("etaShow", true);\n'
                  '        navShow = sp.getBoolean("navShow", true);', 1)
    s = s.replace('                .putInt("srvAlpha", srvAlpha).putBoolean("srvShow", srvShow)',
                  '                .putInt("srvAlpha", srvAlpha).putBoolean("srvShow", srvShow)\n'
                  '                .putBoolean("etaShow", etaShow).putBoolean("navShow", navShow)', 1)
    s = s.replace('    static synchronized void applySrv(Context c, int x, int y, float sc) {',
                  '    static synchronized void setShow(Context c, boolean eta, boolean nav) {\n'
                  '        etaShow = eta;\n'
                  '        navShow = nav;\n'
                  '        save(c);\n'
                  '    }\n\n'
                  '    static synchronized void applySrv(Context c, int x, int y, float sc) {', 1)
    wr(p, s)
    print('config show flags ok')
