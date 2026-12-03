import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def rd(p):
    return io.open(p, encoding='utf-8').read()


def wr(p, s):
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)


# ---------- EtaBootstrap ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = rd(p)
if 'EX_SRV_FG' not in s:
    s = s.replace('    static final String EX_SRV_SCALE = "srvScale";',
                  '    static final String EX_SRV_SCALE = "srvScale";\n'
                  '    static final String EX_SRV_FG = "srvFg";\n'
                  '    static final String EX_SRV_BG = "srvBg";\n'
                  '    static final String EX_SRV_ALPHA = "srvAlpha";\n'
                  '    static final String EX_SRV_SHOW = "srvShow";', 1)
old = '''            float ssc = intent.getFloatExtra(EX_SRV_SCALE, EtaConfig.srvScale);
            EtaConfig.applySrv(context, sx, sy, ssc);'''
new = '''            float ssc = intent.getFloatExtra(EX_SRV_SCALE, EtaConfig.srvScale);
            int sFg = intent.getIntExtra(EX_SRV_FG, EtaConfig.srvFg);
            int sBg = intent.getIntExtra(EX_SRV_BG, EtaConfig.srvBg);
            int sA = intent.getIntExtra(EX_SRV_ALPHA, EtaConfig.srvAlpha);
            boolean sShow = intent.getBooleanExtra(EX_SRV_SHOW, EtaConfig.srvShow);
            EtaConfig.applySrv(context, sx, sy, ssc, sFg, sBg, sA, sShow);'''
assert old in s
s = s.replace(old, new, 1)
if 'i.putExtra(EX_SRV_SCALE, EtaConfig.srvScale);' in s and 'EX_SRV_FG, EtaConfig.srvFg' not in s:
    s = s.replace('            i.putExtra(EX_SRV_SCALE, EtaConfig.srvScale);',
                  '            i.putExtra(EX_SRV_SCALE, EtaConfig.srvScale);\n'
                  '            i.putExtra(EX_SRV_FG, EtaConfig.srvFg);\n'
                  '            i.putExtra(EX_SRV_BG, EtaConfig.srvBg);\n'
                  '            i.putExtra(EX_SRV_ALPHA, EtaConfig.srvAlpha);\n'
                  '            i.putExtra(EX_SRV_SHOW, EtaConfig.srvShow);', 1)
# 隐藏开关：导航数据更新处
old2 = '''        ServiceAreaOverlay.update(context, sapaName,'''
new2 = '''        if (!EtaConfig.srvShow) {
            ServiceAreaOverlay.hide();
            return;
        }
        ServiceAreaOverlay.update(context, sapaName,'''
if old2 in s and 'if (!EtaConfig.srvShow)' not in s:
    s = s.replace(old2, new2, 1)
# 距离保留 1 位小数：用米换算
if 'formatSapaKm' not in s:
    s = s.replace('    private static String formatDistance(int m) {',
                  '    private static String formatSapaKm(int m) {\n'
                  '        if (m < 0) {\n'
                  '            return "";\n'
                  '        }\n'
                  '        return String.format(java.util.Locale.US, "%.1f公里", m / 1000f);\n'
                  '    }\n\n'
                  '    private static String formatDistance(int m) {', 1)
    s = s.replace('''                sapaDistAuto.length() > 0 ? sapaDistAuto : formatDistance(sapaDist),
                nextSapaName,
                nextSapaDistAuto.length() > 0 ? nextSapaDistAuto : formatDistance(nextSapaDist),''',
                  '''                formatSapaKm(sapaDist),
                nextSapaName,
                formatSapaKm(nextSapaDist),''', 1)
wr(p, s)
print('bootstrap ok')

# ---------- ServiceAreaView: 颜色/透明度 + 距离独立垂直居中 ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'ServiceAreaView.java')
s = rd(p)
if 'void setStyle(' not in s:
    s = s.replace('    void setScale(float s) {',
                  '    void setStyle(int fg, int bg, int alpha) {\n'
                  '        int fgc = 0xFF000000 | (fg & 0x00FFFFFF);\n'
                  '        int bgc = 0xFF000000 | (bg & 0x00FFFFFF);\n'
                  '        if (bgPaint.getColor() != bgc) {\n'
                  '            bgPaint.setColor(bgc);\n'
                  '        }\n'
                  '        namePaint.setColor(fgc);\n'
                  '        distPaint.setColor(fgc);\n'
                  '        setAlpha(Math.max(0, Math.min(255, alpha)));\n'
                  '        invalidate();\n'
                  '    }\n\n'
                  '    void setScale(float s) {', 1)
wr(p, s)
print('view style ok')

# ---------- ServiceAreaOverlay: applyConfig 应用样式/可见性 ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'ServiceAreaOverlay.java')
s = rd(p)
if 'v.setStyle(' not in s:
    s = s.replace('        v.setScale(EtaConfig.srvScale);',
                  '        v.setStyle(EtaConfig.srvFg, EtaConfig.srvBg, EtaConfig.srvAlpha);\n'
                  '        v.setScale(EtaConfig.srvScale);', 1)
    s = s.replace('''            v.setScale(EtaConfig.srvScale);
            centerAndClamp();''','''            v.setStyle(EtaConfig.srvFg, EtaConfig.srvBg, EtaConfig.srvAlpha);
            v.setScale(EtaConfig.srvScale);
            if (!EtaConfig.srvShow) {
                hide();
            }
            centerAndClamp();''', 1)
wr(p, s)
print('overlay style ok')
