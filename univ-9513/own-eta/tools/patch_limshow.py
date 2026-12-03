import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def rd(p):
    return io.open(p, encoding='utf-8').read()


def wr(p, s):
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)


# EtaConfig: limShow
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaConfig.java')
s = rd(p)
if 'limShow' not in s:
    s = s.replace('    static volatile boolean etaShow = true;',
                  '    static volatile boolean etaShow = true;\n    static volatile boolean limShow = true;', 1)
    s = s.replace('        etaShow = sp.getBoolean("etaShow", true);',
                  '        etaShow = sp.getBoolean("etaShow", true);\n        limShow = sp.getBoolean("limShow", true);', 1)
    s = s.replace('                .putBoolean("etaShow", etaShow).putBoolean("navShow", navShow)',
                  '                .putBoolean("etaShow", etaShow).putBoolean("navShow", navShow)\n'
                  '                .putBoolean("limShow", limShow)', 1)
    s = s.replace('    static synchronized void setShow(Context c, boolean eta, boolean nav) {\n'
                  '        etaShow = eta;\n        navShow = nav;\n        save(c);\n    }',
                  '    static synchronized void setShow(Context c, boolean eta, boolean nav) {\n'
                  '        etaShow = eta;\n        navShow = nav;\n        save(c);\n    }\n\n'
                  '    static synchronized void setLimShow(Context c, boolean show) {\n'
                  '        limShow = show;\n        save(c);\n    }', 1)
    wr(p, s)
    print('config limShow ok')

# EtaBootstrap
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = rd(p)
if 'EX_LIM_SHOW' not in s:
    s = s.replace('    static final String EX_NAV_SHOW = "navShow";',
                  '    static final String EX_NAV_SHOW = "navShow";\n    static final String EX_LIM_SHOW = "limShow";', 1)
old = '''            EtaConfig.setShow(context, eShow, nShow);'''
new = '''            EtaConfig.setShow(context, eShow, nShow);
            boolean lShow = intent.getBooleanExtra(EX_LIM_SHOW, EtaConfig.limShow);
            EtaConfig.setLimShow(context, lShow);
            SpeedLimitOverlay.applyConfig();'''
assert old in s
s = s.replace(old, new, 1)
anchor = '            i.putExtra(EX_NAV_SHOW, EtaConfig.navShow);'
if 'EX_LIM_SHOW, EtaConfig.limShow' not in s:
    s = s.replace(anchor, anchor + '\n            i.putExtra(EX_LIM_SHOW, EtaConfig.limShow);', 1)
old2 = '        SpeedLimitOverlay.update(limitedSpeed, road);'
new2 = '''        if (EtaConfig.limShow) {
            SpeedLimitOverlay.update(limitedSpeed, road);
        } else {
            SpeedLimitOverlay.hide();
        }'''
assert old2 in s
s = s.replace(old2, new2, 1)
wr(p, s)
print('bootstrap limShow ok')

# SpeedLimitOverlay applyConfig hide
p = os.path.join(own, 'src', 'com', 'dsheta', 'SpeedLimitOverlay.java')
s = rd(p)
if 'EtaConfig.limShow' not in s:
    s = s.replace('    static void applyConfig() {',
                  '    static void applyConfig() {\n'
                  '        if (!EtaConfig.limShow) {\n'
                  '            hide();\n'
                  '            return;\n'
                  '        }', 1)
    wr(p, s)
    print('speedlimit overlay hide ok')

# Tuner: limShow 复选框
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = rd(p)
if 'limShow' not in s:
    s = s.replace('    private boolean navShow = true;',
                  '    private boolean navShow = true;\n    private boolean limShow = true;', 1)
    s = s.replace('        navShow = intent.getBooleanExtra("navShow", navShow);',
                  '        navShow = intent.getBooleanExtra("navShow", navShow);\n        limShow = intent.getBooleanExtra("limShow", limShow);', 1)
    s = s.replace('        i.putExtra("navShow", navShow);',
                  '        i.putExtra("navShow", navShow);\n        i.putExtra("limShow", limShow);', 1)
    # 在 buildLimContent 的 tvStatus 前插入复选框（第二次出现 tvStatus）
    first = s.find('        tvStatus = text("", 14, 0xFF7DD3A0, false);')
    second = s.find('        tvStatus = text("", 14, 0xFF7DD3A0, false);', first + 1)
    assert second > 0
    insert = '''        android.widget.CheckBox cbLim = new android.widget.CheckBox(this);
        cbLim.setText("显示限速卡");
        cbLim.setTextColor(0xFFE6EAF2);
        cbLim.setChecked(limShow);
        cbLim.setPadding(0, dp(10), 0, 0);
        cbLim.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                limShow = v;
            }
        });
        contentBox.addView(cbLim);

'''
    s = s[:second] + insert + s[second:]
    wr(p, s)
    print('tuner lim checkbox ok')
