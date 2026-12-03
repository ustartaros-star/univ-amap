import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = io.open(p, encoding='utf-8').read()

# refreshSliders: SRV 分支补 a/fg/bg（与其它面板一致）
s = s.replace('''        } else if (CMP_SRV.equals(selected)) {
            x = srvX;
            y = srvY;
            sc = srvScale;
        } else if (CMP_NAV.equals(selected)) {''',
              '''        } else if (CMP_SRV.equals(selected)) {
            x = srvX;
            y = srvY;
            sc = srvScale;
            a = srvAlpha;
            fg = srvFg;
            bg = srvBg;
        } else if (CMP_NAV.equals(selected)) {''', 1)

# 重写 buildSrvContent，采用与其它卡片一致的“位置与缩放 / 透明度与颜色”两组结构
m = re.search(r'    private void buildSrvContent\(\) \{.*?\n    \}\n', s, re.S)
assert m, 'buildSrvContent missing'
new = '''    private void buildSrvContent() {
        TextView hint = text("服务区预告卡：绿底两行（服务区名 + 距离）+ 设施图标 + 建设中标记；坐标以卡片中心点为参考。",
                13, 0xFF8A93A0, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        contentBox.addView(hint);

        LinearLayout panel = groupBox("位置与缩放");
        tvX = new TextView(this);
        sbX = addSliderRow(panel, "X 中心（px）", 0, X_MAX, tvX);
        tvY = new TextView(this);
        sbY = addSliderRow(panel, "Y 中心（px）", 0, Y_MAX, tvY);
        tvScale = new TextView(this);
        sbScale = addSliderRow(panel, "缩放（%）", SCALE_MIN, SCALE_MAX, tvScale);
        contentBox.addView(panel);

        LinearLayout panelColor = groupBox("透明度与颜色");
        tvAlpha = new TextView(this);
        sbAlpha = addSliderRow(panelColor, "透明度（%）", 0, ALPHA_MAX, tvAlpha);
        panelColor.addView(text("前景色（服务区名/距离文字）", 13, 0xFF8A93A0, false));
        vFgPreview = colorPreview(0xFFFFFFFF);
        panelColor.addView(vFgPreview, previewParams());
        tvFgR = new TextView(this);
        sbFgR = addSliderRow(panelColor, "R", 0, RGB_MAX, tvFgR);
        tvFgG = new TextView(this);
        sbFgG = addSliderRow(panelColor, "G", 0, RGB_MAX, tvFgG);
        tvFgB = new TextView(this);
        sbFgB = addSliderRow(panelColor, "B", 0, RGB_MAX, tvFgB);
        panelColor.addView(text("背景色（卡片底色）", 13, 0xFF8A93A0, false));
        vBgPreview = colorPreview(0xFF14684A);
        panelColor.addView(vBgPreview, previewParams());
        tvBgR = new TextView(this);
        sbBgR = addSliderRow(panelColor, "R", 0, RGB_MAX, tvBgR);
        tvBgG = new TextView(this);
        sbBgG = addSliderRow(panelColor, "G", 0, RGB_MAX, tvBgG);
        tvBgB = new TextView(this);
        sbBgB = addSliderRow(panelColor, "B", 0, RGB_MAX, tvBgB);
        contentBox.addView(panelColor);

        android.widget.CheckBox cbShow = new android.widget.CheckBox(this);
        cbShow.setText("显示服务区卡片");
        cbShow.setTextColor(0xFFE6EAF2);
        cbShow.setChecked(srvShow);
        cbShow.setPadding(0, dp(8), 0, 0);
        cbShow.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                srvShow = v;
            }
        });
        contentBox.addView(cbShow);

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
s = s[:m.start()] + new + s[m.end():]
io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
print('srv panel restyled')
