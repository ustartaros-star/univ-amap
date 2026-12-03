import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def rd(p):
    return io.open(p, encoding='utf-8').read()


def wr(p, s):
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)


# ---------- EtaConfig: dpiMain/dpiInst ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaConfig.java')
s = rd(p)
if 'dpiMain' not in s:
    s = s.replace('    static volatile boolean limShow = true;',
                  '    static volatile boolean limShow = true;\n'
                  '    static volatile int dpiMain = 0;   /* 0=原版 */\n'
                  '    static volatile int dpiInst = 0;', 1)
    s = s.replace('        limShow = sp.getBoolean("limShow", true);',
                  '        limShow = sp.getBoolean("limShow", true);\n'
                  '        dpiMain = sp.getInt("dpiMain", 0);\n'
                  '        dpiInst = sp.getInt("dpiInst", 0);', 1)
    s = s.replace('                .putBoolean("limShow", limShow)',
                  '                .putBoolean("limShow", limShow)\n'
                  '                .putInt("dpiMain", dpiMain).putInt("dpiInst", dpiInst)', 1)
    s = s.replace('        limShow = true;\n        save(c);',
                  '        limShow = true;\n        dpiMain = 0;\n        dpiInst = 0;\n        save(c);', 1)
    s = s.replace('    static synchronized void setLimShow(Context c, boolean show) {',
                  '    static synchronized void applyDpi(Context c, int main, int inst) {\n'
                  '        dpiMain = clampInt(main, 0, 640);\n'
                  '        dpiInst = clampInt(inst, 0, 640);\n'
                  '        save(c);\n'
                  '    }\n\n'
                  '    static synchronized void setLimShow(Context c, boolean show) {', 1)
    wr(p, s)
    print('EtaConfig dpi ok')

# ---------- EtaBootstrap: 协议 + 静态 dpi 覆盖 ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = rd(p)
if 'EX_DPI_MAIN' not in s:
    s = s.replace('    static final String EX_LIM_SHOW = "limShow";',
                  '    static final String EX_LIM_SHOW = "limShow";\n'
                  '    static final String EX_DPI_MAIN = "dpiMain";\n'
                  '    static final String EX_DPI_INST = "dpiInst";', 1)
    old = '            boolean lShow = intent.getBooleanExtra(EX_LIM_SHOW, EtaConfig.limShow);'
    assert old in s
    s = s.replace(old, old + '\n'
                  '            int dMain = intent.getIntExtra(EX_DPI_MAIN, EtaConfig.dpiMain);\n'
                  '            int dInst = intent.getIntExtra(EX_DPI_INST, EtaConfig.dpiInst);\n'
                  '            EtaConfig.applyDpi(context, dMain, dInst);', 1)
    anchor = '            i.putExtra(EX_LIM_SHOW, EtaConfig.limShow);'
    if anchor in s and 'EX_DPI_MAIN, EtaConfig.dpiMain' not in s:
        s = s.replace(anchor, anchor + '\n'
                      '            i.putExtra(EX_DPI_MAIN, EtaConfig.dpiMain);\n'
                      '            i.putExtra(EX_DPI_INST, EtaConfig.dpiInst);', 1)
    helper = '''
    /** 供 MapSurfaceView.getMapSurfaceDpi 调用：返回 0 表示用原版，>0 为覆盖值。 */
    public static int dpiOverride(int screenId) {
        try {
            int v = (screenId == 0) ? EtaConfig.dpiMain : EtaConfig.dpiInst;
            return v > 0 ? v : 0;
        } catch (Throwable t) {
            return 0;
        }
    }
'''
    idx = s.find('    /** 供 base 层 smali 调用：资源 id 名称回退')
    assert idx > 0
    s = s[:idx] + helper + '\n' + s[idx:]
    wr(p, s)
    print('EtaBootstrap dpi ok')

# ---------- smali: MapSurfaceView.getMapSurfaceDpi 开头注入 ----------
p = os.path.join(own, 'work', 'feiping', 'smali', 'com', 'autonavi', 'amapauto',
                 'MapSurfaceView.smali')
s = io.open(p, encoding='utf-8', errors='replace').read()
if 'dpiOverride' not in s:
    m = re.search(r'\.method public static getMapSurfaceDpi\(I\)I\r?\n    \.locals 6\r?\n', s)
    assert m, 'getMapSurfaceDpi head'
    inject = ('\n    invoke-static {p0}, Lcom/dsheta/EtaBootstrap;->dpiOverride(I)I\n\n'
              '    move-result v0\n\n'
              '    if-lez v0, :dsh_dpi_use\n\n'
              '    return v0\n\n'
              '    :dsh_dpi_use\n')
    s = s.replace(m.group(0), m.group(0) + inject, 1)
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('MapSurfaceView dpi injected')
