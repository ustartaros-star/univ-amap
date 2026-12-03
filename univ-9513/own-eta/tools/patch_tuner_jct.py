import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = io.open(p, encoding='utf-8', newline='').read()

if 'CMP_JCT' in s:
    print('tuner already patched for jct')
    raise SystemExit(0)

# 1) 常量与启用
s = s.replace(
    '    private static final String CMP_NAV = "\u5bfc\u822a\u5361";',
    '    private static final String CMP_NAV = "\u5bfc\u822a\u5361";\n'
    '    private static final String CMP_JCT = "\u8def\u53e3\u653e\u5927\u56fe";', 1)
s = s.replace(
    '    private static final boolean[] CMP_ENABLED = {true, true, false, false};',
    '    private static final boolean[] CMP_ENABLED = {true, true, false, true};', 1)

# 2) 状态字段
anchor = '    private int navAlpha = 255, navFg = 0xFFFFFFFF, navBg = 0xFF040406;'
add = (anchor + '\n'
       '    private int jctX = 1436, jctY = 213;\n'
       '    private float jctScale = 1f;\n'
       '    private boolean jctDemo = false;')
assert anchor in s
s = s.replace(anchor, add, 1)

# 3) 状态接收
anchor = '            navBg = intent.getIntExtra("navBg", navBg);'
add = (anchor + '\n'
       '            jctX = intent.getIntExtra("jctX", jctX);\n'
       '            jctY = intent.getIntExtra("jctY", jctY);\n'
       '            jctScale = intent.getFloatExtra("jctScale", jctScale);\n'
       '            jctDemo = intent.getBooleanExtra("jctDemo", jctDemo);')
assert anchor in s
s = s.replace(anchor, add, 1)

# 4) buildContent 分支
anchor = ('        boolean eta = CMP_ETA.equals(selected);\n'
          '        boolean nav = CMP_NAV.equals(selected);\n')
add = anchor + ('        if (CMP_JCT.equals(selected)) {\n'
                '            buildJctContent();\n'
                '            return;\n'
                '        }\n')
assert anchor in s
s = s.replace(anchor, add, 1)

# 5) buildJctContent 方法（插到 groupBox 前）
anchor = ('    private LinearLayout groupBox(String title) {')
method = '''    /** 路口放大图面板：X/Y/缩放 + 示例块开关。 */
    private void buildJctContent() {
        TextView title = text(selected, 24, 0xFFFFFFFF, true);
        contentBox.addView(title);

        TextView hint = text("路口放大图由引擎绘制；此处调整其目标位置与大小，"
                + "可用「示例块」在副屏上预览该位置/大小（1920×610 可用区）。",
                13, 0xFF8A93A0, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        contentBox.addView(hint);

        LinearLayout panel = groupBox("位置与缩放");
        tvX = new TextView(this);
        sbX = addSliderRow(panel, "X 偏移（px）", 0, X_MAX, tvX);
        tvY = new TextView(this);
        sbY = addSliderRow(panel, "Y 偏移（px）", 0, Y_MAX, tvY);
        tvScale = new TextView(this);
        sbScale = addSliderRow(panel, "缩放（%）", SCALE_MIN, SCALE_MAX, tvScale);
        contentBox.addView(panel);

        LinearLayout demoBox = groupBox("示例块");
        TextView demoHint = text("在副屏上按当前 X/Y/缩放显示一个纯色块，用于核对位置与大小。",
                13, 0xFF8A93A0, false);
        contentBox.addView(demoBox);
        demoBox.addView(demoHint);
        final Button demoBtn = button("显示示例块", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                jctDemo = !jctDemo;
                sendCfg("apply");
                refreshSliders();
            }
        });
        LinearLayout demoRow = new LinearLayout(this);
        demoRow.setOrientation(LinearLayout.HORIZONTAL);
        demoRow.setPadding(0, dp(10), 0, dp(4));
        demoRow.addView(demoBtn, rowParams());
        demoBox.addView(demoRow);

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
        buttons.addView(button("应用", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCfg("apply");
            }
        }), rowParams());
        buttons.addView(button("读取当前", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                query();
            }
        }), rowParams());
        buttons.addView(button("恢复默认", new View.OnClickListener() {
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
        demoBtn.setText(jctDemo ? "隐藏示例块" : "显示示例块");
    }

'''
assert anchor in s
s = s.replace(anchor, method + anchor, 1)

# 6) captureCurrent 增加 jct 分支
anchor = '        if (CMP_NAV.equals(selected)) {\n            navX = x;'
add = ('        if (CMP_JCT.equals(selected)) {\n'
       '            jctX = x;\n'
       '            jctY = y;\n'
       '            jctScale = s;\n'
       '            return;\n'
       '        }\n'
       + anchor)
assert anchor in s
s = s.replace(anchor, add, 1)

# 7) refreshSliders 增加 jct 分支
anchor = ('        if (CMP_NAV.equals(selected)) {\n'
          '            x = navX;')
add = ('        if (CMP_JCT.equals(selected)) {\n'
       '            x = jctX;\n'
       '            y = jctY;\n'
       '            s = jctScale;\n'
       '            a = 255;\n'
       '            fg = 0xFFFFFFFF;\n'
       '            bg = 0xFF000000;\n'
       '        } else if (CMP_NAV.equals(selected)) {\n'
       '            x = navX;')
assert anchor in s
s = s.replace(anchor, add, 1)

# 8) sendCfg 增加 jct 参数
anchor = '                i.putExtra("navBg", navBg);'
add = (anchor + '\n'
       '                i.putExtra("jctX", jctX);\n'
       '                i.putExtra("jctY", jctY);\n'
       '                i.putExtra("jctScale", jctScale);\n'
       '                i.putExtra("jctDemo", jctDemo);')
assert anchor in s
s = s.replace(anchor, add, 1)

io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('tuner jct patched')
