import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = io.open(p, encoding='utf-8').read()

# 1) 字段
if 'srvAlpha' not in s:
    s = s.replace('    private float srvScale = 1f;',
                  '    private float srvScale = 1f;\n'
                  '    private int srvAlpha = 255;\n'
                  '    private int srvFg = 0xFFFFFFFF;\n'
                  '    private int srvBg = 0xFF14684A;\n'
                  '    private boolean srvShow = true;', 1)
# 2) 状态回读
if 'srvAlpha = intent.getIntExtra' not in s:
    s = s.replace('        srvScale = intent.getFloatExtra("srvScale", srvScale);',
                  '        srvScale = intent.getFloatExtra("srvScale", srvScale);\n'
                  '        srvAlpha = intent.getIntExtra("srvAlpha", srvAlpha);\n'
                  '        srvFg = intent.getIntExtra("srvFg", srvFg);\n'
                  '        srvBg = intent.getIntExtra("srvBg", srvBg);\n'
                  '        srvShow = intent.getBooleanExtra("srvShow", srvShow);', 1)
# 3) applyCurrent: SRV 分支补颜色/透明度
s = s.replace('''        } else if (CMP_SRV.equals(selected)) {
            srvX = x;
            srvY = y;
            srvScale = sc;
        } else {''', '''        } else if (CMP_SRV.equals(selected)) {
            srvX = x;
            srvY = y;
            srvScale = sc;
            srvAlpha = a;
            srvFg = fg;
            srvBg = bg;
        } else {''', 1)
# 4) refreshSliders: SRV 分支读颜色/透明度
s = s.replace('''        } else if (CMP_SRV.equals(selected)) {
            x = srvX;
            y = srvY;
            sc = srvScale;
        } else if (CMP_NAV.equals(selected)) {''', '''        } else if (CMP_SRV.equals(selected)) {
            x = srvX;
            y = srvY;
            sc = srvScale;
            a = srvAlpha;
            fg = srvFg;
            bg = srvBg;
        } else if (CMP_NAV.equals(selected)) {''', 1)
# 5) 发送配置补字段
s = s.replace('''        i.putExtra("srvScale", srvScale);''', '''        i.putExtra("srvScale", srvScale);
        i.putExtra("srvAlpha", srvAlpha);
        i.putExtra("srvFg", srvFg);
        i.putExtra("srvBg", srvBg);
        i.putExtra("srvShow", srvShow);''', 1)

# 6) buildSrvContent 扩展：透明度 + 前/背景色 + 显示开关
m = re.search(r'    private void buildSrvContent\(\) \{.*?\n    \}\n', s, re.S)
assert m, 'buildSrvContent not found'
new_method = '''    private void buildSrvContent() {
        TextView hint = text("服务区预告卡：绿底两行（服务区名 + 距离）+ 设施图标 + 建设中标记；"
                + "坐标以卡片中心点为参考。", 13, 0xFF8A93A0, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        contentBox.addView(hint);

        LinearLayout panel = groupBox("位置与缩放");
        tvX = new TextView(this);
        sbX = addSliderRow(panel, "X 中心（px）", 0, X_MAX, tvX);
        tvY = new TextView(this);
        sbY = addSliderRow(panel, "Y 中心（px）", 0, Y_MAX, tvY);
        tvScale = new TextView(this);
        sbScale = addSliderRow(panel, "缩放（%）", SCALE_MIN, SCALE_MAX, tvScale);
        tvAlpha = new TextView(this);
        sbAlpha = addSliderRow(panel, "透明度（0-255）", 0, ALPHA_MAX, tvAlpha);
        contentBox.addView(panel);

        LinearLayout colors = groupBox("颜色");
        tvFg = new TextView(this);
        sbFgR = addSliderRow(colors, "前景 R", 0, 255, tvFg);
        sbFgG = addSliderRow(colors, "前景 G", 0, 255, null);
        sbFgB = addSliderRow(colors, "前景 B", 0, 255, null);
        tvBg = new TextView(this);
        sbBgR = addSliderRow(colors, "背景 R", 0, 255, tvBg);
        sbBgG = addSliderRow(colors, "背景 G", 0, 255, null);
        sbBgB = addSliderRow(colors, "背景 B", 0, 255, null);
        contentBox.addView(colors);

        cbSrvShow = new android.widget.CheckBox(this);
        cbSrvShow.setText("显示服务区卡片");
        cbSrvShow.setTextColor(0xFFE6EAF2);
        cbSrvShow.setChecked(srvShow);
        cbSrvShow.setPadding(0, dp(8), 0, 0);
        cbSrvShow.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                srvShow = isChecked;
            }
        });
        contentBox.addView(cbSrvShow);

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
        sbAlpha.setOnSeekBarChangeListener(l);
        sbFgR.setOnSeekBarChangeListener(l);
        sbFgG.setOnSeekBarChangeListener(l);
        sbFgB.setOnSeekBarChangeListener(l);
        sbBgR.setOnSeekBarChangeListener(l);
        sbBgG.setOnSeekBarChangeListener(l);
        sbBgB.setOnSeekBarChangeListener(l);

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
    }
'''
s = s[:m.start()] + new_method + s[m.end():]
if 'cbSrvShow' not in s.split('buildSrvContent')[0]:
    s = s.replace('    private float srvScale = 1f;',
                  '    private float srvScale = 1f;\n    private android.widget.CheckBox cbSrvShow;', 1)
io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
print('tuner srv panel patched')
