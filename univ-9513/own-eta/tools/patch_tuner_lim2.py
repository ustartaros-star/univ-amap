import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = io.open(p, encoding='utf-8', newline='').read()

if 'CMP_LIM' in s:
    print('tuner already patched')
    raise SystemExit(0)

Q = '"'

# 1) 常量与启用
s = s.replace('private static final String CMP_NAV = ' + Q + '导航卡' + Q + ';',
              'private static final String CMP_NAV = ' + Q + '导航卡' + Q + ';\n'
              '    private static final String CMP_LIM = ' + Q + '限速道路' + Q + ';', 1)
s = s.replace('{true, true, false, false, false, false, false, false, false}',
              '{true, true, true, false, false, false, false, false, false}', 1)

# 2) 字段
s = s.replace('private int navAlpha = 255, navFg = 0xFFFFFFFF, navBg = 0xFF040406;',
              'private int navAlpha = 255, navFg = 0xFFFFFFFF, navBg = 0xFF040406;\n'
              '    private int limX = 760, limY = 500;\n'
              '    private float limScale = 1f;', 1)

# 3) 接收
s = s.replace('navBg = intent.getIntExtra(' + Q + 'navBg' + Q + ', navBg);',
              'navBg = intent.getIntExtra(' + Q + 'navBg' + Q + ', navBg);\n'
              '            limX = intent.getIntExtra(' + Q + 'limX' + Q + ', limX);\n'
              '            limY = intent.getIntExtra(' + Q + 'limY' + Q + ', limY);\n'
              '            limScale = intent.getFloatExtra(' + Q + 'limScale' + Q + ', limScale);', 1)

# 4) buildContent 分支
s = s.replace('        boolean eta = CMP_ETA.equals(selected);',
              '        if (CMP_LIM.equals(selected)) {\n'
              '            buildLimContent();\n'
              '            return;\n'
              '        }\n'
              '        boolean eta = CMP_ETA.equals(selected);', 1)

# 5) captureCurrent 限速分支
s = s.replace('        int a = Math.round(sbAlpha.getProgress() * 255f / ALPHA_MAX);',
              '        if (CMP_LIM.equals(selected)) {\n'
              '            limX = x;\n'
              '            limY = y;\n'
              '            limScale = sc;\n'
              '            return;\n'
              '        }\n'
              '        int a = Math.round(sbAlpha.getProgress() * 255f / ALPHA_MAX);', 1)

# 6) refreshSliders 分支
old = ('        if (CMP_NAV.equals(selected)) {\n'
       '            x = navX;')
new = ('        if (CMP_LIM.equals(selected)) {\n'
       '            x = limX;\n'
       '            y = limY;\n'
       '            sc = limScale;\n'
       '        } else if (CMP_NAV.equals(selected)) {\n'
       '            x = navX;')
assert old in s, 'refresh anchor'
s = s.replace(old, new, 1)

# 7) sendCfg
s = s.replace('                i.putExtra(' + Q + 'navBg' + Q + ', navBg);',
              '                i.putExtra(' + Q + 'navBg' + Q + ', navBg);\n'
              '                i.putExtra(' + Q + 'limX' + Q + ', limX);\n'
              '                i.putExtra(' + Q + 'limY' + Q + ', limY);\n'
              '                i.putExtra(' + Q + 'limScale' + Q + ', limScale);', 1)

# 8) buildLimContent 方法
method = '''    private void buildLimContent() {
        TextView hint = text("\u9650\u901f + \u5f53\u524d\u9053\u8def\u5361\u7247\uff1a\u7ea2\u5708\u9650\u901f + \u8def\u540d\uff0c\u53ef\u8c03\u6574\u4f4d\u7f6e/\u7f29\u653e\u3002",
                13, 0xFF8A93A0, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        contentBox.addView(hint);
        LinearLayout panel = groupBox("\u4f4d\u7f6e\u4e0e\u7f29\u653e");
        tvX = new TextView(this);
        sbX = addSliderRow(panel, "X \u504f\u79fb\uff08px\uff09", 0, X_MAX, tvX);
        tvY = new TextView(this);
        sbY = addSliderRow(panel, "Y \u504f\u79fb\uff08px\uff09", 0, Y_MAX, tvY);
        tvScale = new TextView(this);
        sbScale = addSliderRow(panel, "\u7f29\u653e\uff08%\uff09", SCALE_MIN, SCALE_MAX, tvScale);
        contentBox.addView(panel);
        SeekBar.OnSeekBarChangeListener l = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    captureCurrent();
                }
                syncLabels();
            }
            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        };
        sbX.setOnSeekBarChangeListener(l);
        sbY.setOnSeekBarChangeListener(l);
        sbScale.setOnSeekBarChangeListener(l);
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(14), 0, dp(6));
        buttons.addView(button("\u5e94\u7528", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCfg("apply");
            }
        }), rowParams());
        buttons.addView(button("\u8bfb\u53d6\u5f53\u524d", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                query();
            }
        }), rowParams());
        buttons.addView(button("\u6062\u590d\u9ed8\u8ba4", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCfg("reset");
            }
        }), rowParams());
        contentBox.addView(buttons);
        tvStatus = text("", 14, 0xFF7DD3A0, false);
        tvStatus.setPadding(0, dp(4), 0, 0);
        contentBox.addView(tvStatus);
        refreshSliders();
    }

'''
anchor = '    private LinearLayout groupBox(String title) {'
assert anchor in s, 'groupBox anchor'
s = s.replace(anchor, method + anchor, 1)

io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('tuner lim patched')
