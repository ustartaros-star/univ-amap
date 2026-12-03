import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = io.open(p, encoding='utf-8').read()

# 1) 常量/菜单
if 'CMP_OTHER' not in s:
    s = s.replace('    private static final String CMP_LIM = "限速道路";',
                  '    private static final String CMP_LIM = "限速道路";\n'
                  '    private static final String CMP_OTHER = "其它设置";', 1)
    s = s.replace('private static final String[] CMP_NAMES = {"ETA", "导航卡", "服务区", "限速道路"};',
                  'private static final String[] CMP_NAMES = {"ETA", "导航卡", "服务区", "限速道路", "其它设置"};', 1)
    s = s.replace('private static final boolean[] CMP_ENABLED = {true, true, true, true};',
                  'private static final boolean[] CMP_ENABLED = {true, true, true, true, true};', 1)
    # 2) 字段
    s = s.replace('    private boolean limShow = true;',
                  '    private boolean limShow = true;\n'
                  '    private int dpiMain = 0;\n'
                  '    private int dpiInst = 0;', 1)
    # 3) 状态回读
    s = s.replace('        limShow = intent.getBooleanExtra("limShow", limShow);',
                  '        limShow = intent.getBooleanExtra("limShow", limShow);\n'
                  '        dpiMain = intent.getIntExtra("dpiMain", dpiMain);\n'
                  '        dpiInst = intent.getIntExtra("dpiInst", dpiInst);', 1)
    # 4) 下发
    s = s.replace('        i.putExtra("limShow", limShow);',
                  '        i.putExtra("limShow", limShow);\n'
                  '        i.putExtra("dpiMain", dpiMain);\n'
                  '        i.putExtra("dpiInst", dpiInst);', 1)
    # 5) buildContent 分发
    s = s.replace('''        if (CMP_SRV.equals(selected)) {
            buildSrvContent();
            return;
        }''','''        if (CMP_SRV.equals(selected)) {
            buildSrvContent();
            return;
        }
        if (CMP_OTHER.equals(selected)) {
            buildOtherContent();
            return;
        }''', 1)

# 6) refreshSliders：OTHER 分支 + 空指针保护
s = s.replace('        sbX.setProgress(clamp(x, 0, X_MAX));',
              '        if (CMP_OTHER.equals(selected)) {\n'
              '            sbX.setProgress(clamp(dpiMain, 0, X_MAX));\n'
              '            sbY.setProgress(clamp(dpiInst, 0, Y_MAX));\n'
              '            syncLabels();\n'
              '            return;\n'
              '        }\n'
              '        sbX.setProgress(clamp(x, 0, X_MAX));', 1)
s = s.replace('''        sbScale.setProgress(clamp((int) Math.round(sc * 100f) - SCALE_MIN,
                0, SCALE_MAX - SCALE_MIN));''','''        if (sbScale != null) {
            sbScale.setProgress(clamp((int) Math.round(sc * 100f) - SCALE_MIN,
                    0, SCALE_MAX - SCALE_MIN));
        }''', 1)

# 7) syncLabels：OTHER 分支 + 保护
s = s.replace('''        tvX.setText(String.valueOf(sbX.getProgress()));
        tvY.setText(String.valueOf(sbY.getProgress()));
        tvScale.setText(String.valueOf(sbScale.getProgress() + SCALE_MIN));''','''        tvX.setText(String.valueOf(sbX.getProgress()));
        tvY.setText(String.valueOf(sbY.getProgress()));
        if (CMP_OTHER.equals(selected)) {
            return;
        }
        if (tvScale != null) {
            tvScale.setText(String.valueOf(sbScale.getProgress() + SCALE_MIN));
        }''', 1)

# 8) captureCurrent：OTHER 分支 + 保护
s = s.replace('''        int x = sbX.getProgress();
        int y = sbY.getProgress();''','''        int x = sbX.getProgress();
        int y = sbY.getProgress();
        if (CMP_OTHER.equals(selected)) {
            dpiMain = x;
            dpiInst = y;
            return;
        }
        if (sbScale == null) {
            return;
        }''', 1)

# 9) buildOtherContent 方法
if 'buildOtherContent' not in s:
    method = '''    private void buildOtherContent() {
        TextView hint = text("其它设置：修改地图渲染 DPI（0=原版）。应用后需重启高德生效。",
                13, 0xFF8A93A0, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        contentBox.addView(hint);

        LinearLayout panel = groupBox("地图 DPI");
        tvX = new TextView(this);
        sbX = addSliderRow(panel, "主屏高德 DPI", 0, 480, tvX);
        tvY = new TextView(this);
        sbY = addSliderRow(panel, "仪表盘（飞屏）DPI", 0, 480, tvY);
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

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(14), 0, dp(6));
        buttons.addView(button("应用", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCfg("apply");
            }
        }), rowParams());
        buttons.addView(button("DPI恢复默认", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sbX.setProgress(0);
                sbY.setProgress(0);
                dpiMain = 0;
                dpiInst = 0;
                sendCfg("apply");
            }
        }), rowParams());
        buttons.addView(button("读取当前", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                query();
            }
        }), rowParams());
        contentBox.addView(buttons);
        tvStatus = text("", 14, 0xFF7DD3A0, false);
        tvStatus.setPadding(0, dp(4), 0, 0);
        contentBox.addView(tvStatus);
        refreshSliders();
    }

'''
    idx = s.find('    private void buildContent() {')
    assert idx > 0
    s = s[:idx] + method + s[idx:]

io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
print('tuner other panel patched')
