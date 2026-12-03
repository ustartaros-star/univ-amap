import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = io.open(p, encoding='utf-8', newline='').read()

if 'CMP_LIM' in s:
    print('tuner already patched')
    raise SystemExit(0)

CMP_LIM_NAME = '\u9650\u901f\u9053\u8def'

# 1) 常量 + 启用
anchor = '    private static final String CMP_NAV = "\u5bfc\u822a\u5361";'
assert anchor in s
s = s.replace(anchor, anchor + '\n    private static final String CMP_LIM = "%s";' % CMP_LIM_NAME, 1)
s = s.replace('    private static final boolean[] CMP_ENABLED = {true, true, false, false, false, false, false, false, false};',
              '    private static final boolean[] CMP_ENABLED = {true, true, true, false, false, false, false, false, false};', 1)

# 2) 状态字段
anchor = '    private int jctX'
# 已无 jct，改为在 navBg 后插入
anchor = '    private int navAlpha = 255, navFg = 0xFFFFFFFF, navBg = 0xFF040406;'
assert anchor in s
s = s.replace(anchor, anchor +
              '\n    private int limX = 760, limY = 500;\n'
              '    private float limScale = 1f;', 1)

# 3) 状态接收
anchor = '            navBg = intent.getIntExtra("navBg", navBg);'
assert anchor in s
s = s.replace(anchor, anchor +
              '\n            limX = intent.getIntExtra("limX", limX);\n'
              '            limY = intent.getIntExtra("limY", limY);\n'
              '            limScale = intent.getFloatExtra("limScale", limScale);', 1)

# 4) buildContent 分支（放 jct 之前不存在，直接放 eta/nav 判断后）
anchor = ('        boolean eta = CMP_ETA.equals(selected);\n'
          '        boolean nav = CMP_NAV.equals(selected);\n')
assert anchor in s
s = s.replace(anchor, anchor +
              '        if (CMP_LIM.equals(selected)) {\n'
              '            buildLimContent();\n'
              '            return;\n'
              '        }\n', 1)

# 5) buildLimContent 方法
anchor = '    private LinearLayout groupBox(String title) {'
method = '''    /** 限速道路面板：位置与缩放（样式固定，参考主屏限速卡）。 */
    private void buildLimContent() {
        TextView hint = text("限速 + 当前道路卡片：红圈限速 + 路名，底部居中显示；"
                + "可调整位置/缩放，超出可用区域自动贴边。", 13, 0xFF8A93A0, false);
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
assert anchor in s
s = s.replace(anchor, method + anchor, 1)

# 6) captureCurrent 限速分支
anchor = '''        int a = Math.round(sbAlpha.getProgress() * 255f / ALPHA_MAX);'''
assert anchor in s
s = s.replace(anchor, '''        if (CMP_LIM.equals(selected)) {
            limX = x;
            limY = y;
            limScale = sc;
            return;
        }
''' + anchor, 1)

# 7) refreshSliders 限速分支
anchor = '        if (CMP_NAV.equals(selected)) {\n            x = navX;'
assert anchor in s
s = s.replace(anchor, '''        if (CMP_LIM.equals(selected)) {
            x = limX;
            y = limY;
            sc = limScale;
        } else if (CMP_NAV.equals(selected)) {
            x = navX;''', 1)

# 8) sendCfg 限速参数
anchor = '                i.putExtra("navBg", navBg);'
assert anchor in s
s = s.replace(anchor, anchor +
              '\n                i.putExtra("limX", limX);\n'
              '                i.putExtra("limY", limY);\n'
              '                i.putExtra("limScale", limScale);', 1)

io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('tuner lim panel patched')
