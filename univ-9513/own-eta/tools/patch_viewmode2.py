import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = io.open(p, encoding='utf-8').read()

# 字段：中控视野
if 'mapScaleMain' not in s:
    s = s.replace('    private int mapScale = 15;', '    private int mapScale = 15;\n    private int mapScaleMain = 15;', 1)
    s = s.replace('        mapScale = intent.getIntExtra("mapScale", mapScale);',
                  '        mapScale = intent.getIntExtra("mapScale", mapScale);\n'
                  '        mapScaleMain = intent.getIntExtra("mapScaleMain", mapScaleMain);', 1)
    s = s.replace('        i.putExtra("mapScale", mapScale);',
                  '        i.putExtra("mapScale", mapScale);\n        i.putExtra("mapScaleMain", mapScaleMain);', 1)

# 重写 buildOtherContent：删除 DPI，仅两项视野
m = re.search(r'    private void buildOtherContent\(\) \{.*?\n    \}\n', s, re.S)
assert m, 'buildOtherContent'
new = '''    private void buildOtherContent() {
        TextView hint = text("地图视野调节：数字越小视野越大（5=大范围，20=最贴近）。应用后会自动重启高德生效。",
                13, 0xFF8A93A0, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        contentBox.addView(hint);

        LinearLayout panel = groupBox("地图视野调节");
        tvX = new TextView(this);
        sbX = addSliderRow(panel, "仪表视野级别（5~20）", 5, 20, tvX);
        tvY = new TextView(this);
        sbY = addSliderRow(panel, "中控视野级别（5~20）", 5, 20, tvY);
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
        buttons.addView(button("应用（将重启高德）", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                restartRequested = true;
                sendCfg("apply");
            }
        }), rowParams());
        buttons.addView(button("视野恢复默认(15)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sbX.setProgress(15);
                sbY.setProgress(15);
                mapScale = 15;
                mapScaleMain = 15;
                restartRequested = true;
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
s = s[:m.start()] + new + s[m.end():]

# captureCurrent OTHER 分支：+5 映射
old_cap = '''        if (CMP_OTHER.equals(selected)) {
            dpiMain = x;
            dpiInst = y;
            if (sbScale != null) {
                mapScale = sbScale.getProgress();
            }
            return;
        }'''
assert old_cap in s, 'capture OTHER'
s = s.replace(old_cap, '''        if (CMP_OTHER.equals(selected)) {
            mapScale = sbX.getProgress() + 5;
            mapScaleMain = sbY.getProgress() + 5;
            return;
        }''', 1)

# refreshSliders OTHER 分支：-5 映射
old_ref = '''            sbX.setProgress(clamp(dpiMain, 0, X_MAX));
            sbY.setProgress(clamp(dpiInst, 0, Y_MAX));
            if (sbScale != null) {
                sbScale.setProgress(clamp(mapScale, 5, 20));
            }'''
assert old_ref in s, 'refresh OTHER'
s = s.replace(old_ref, '''            sbX.setProgress(clamp(mapScale - 5, 0, 15));
            sbY.setProgress(clamp(mapScaleMain - 5, 0, 15));''', 1)

# syncLabels OTHER 分支：+5 显示，且不做 DPI 标签
old_sync = '''        if (CMP_OTHER.equals(selected)) {
            if (tvScale != null && sbScale != null) {
                tvScale.setText(String.valueOf(sbScale.getProgress()));
            }
            return;
        }'''
assert old_sync in s, 'sync OTHER'
s = s.replace(old_sync, '''        if (CMP_OTHER.equals(selected)) {
            tvX.setText(String.valueOf(sbX.getProgress() + 5));
            tvY.setText(String.valueOf(sbY.getProgress() + 5));
            return;
        }''', 1)

io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
print('tuner other panel rewritten')

# ---------- 高德侧：写 Large/Widget 两组 ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = io.open(p, encoding='utf-8').read()
if 'EX_MAP_SCALE_MAIN' not in s:
    s = s.replace('    static final String EX_MAP_SCALE = "mapScale";',
                  '    static final String EX_MAP_SCALE = "mapScale";\n'
                  '    static final String EX_MAP_SCALE_MAIN = "mapScaleMain";', 1)
    old = '''            int mScale = intent.getIntExtra(EX_MAP_SCALE, -100);
            if (mScale != -100) {
                writeMapScale(context, mScale);
            }'''
    assert old in s
    s = s.replace(old, '''            int mScale = intent.getIntExtra(EX_MAP_SCALE, -100);
            int mScaleMain = intent.getIntExtra(EX_MAP_SCALE_MAIN, -100);
            if (mScale != -100 || mScaleMain != -100) {
                writeMapScale(context, mScale, mScaleMain);
            }''', 1)
    s = s.replace('            i.putExtra(EX_MAP_SCALE, readMapScale());',
                  '            i.putExtra(EX_MAP_SCALE, readMapScale(false));\n'
                  '            i.putExtra(EX_MAP_SCALE_MAIN, readMapScale(true));', 1)
    # 重写 read/write
    m = re.search(r'    /\*\* 读取当前覆盖配置里的 MapScaleConfig.*?\n    \}\n', s, re.S)
    assert m
    newread = '''    /** 读取当前覆盖配置里的 MapScaleConfig（main=true 取 Widget，false 取 Large）。 */
    public static int readMapScale(boolean main) {
        try {
            java.io.File f = new java.io.File(MS_PATH);
            if (!f.exists()) {
                return 15;
            }
            String js = readText(f);
            org.json.JSONObject root = new org.json.JSONObject(js);
            org.json.JSONObject maps = root.optJSONObject("MapConfigs");
            if (maps != null) {
                java.util.Iterator<String> it = maps.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    if (main ? k.contains("Widget") : k.contains("Large")) {
                        return maps.optJSONObject(k).optInt("MapScaleConfig", 15);
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        return 15;
    }
'''
    s = s[:m.start()] + newread + s[m.end():]
    m2 = re.search(r'    /\*\* 写入覆盖配置.*?\n    \}\n', s, re.S)
    assert m2, 'writeMapScale'
    newwrite = '''    /** 写入覆盖配置：main=true 改 Widget 系列，否则 Large 系列；value<=0 恢复 15。 */
    public static void writeMapScale(android.content.Context ctx, int large, int main) {
        int vLarge = large <= 0 ? 15 : Math.max(5, Math.min(20, large));
        int vMain = main <= 0 ? 15 : Math.max(5, Math.min(20, main));
        try {
            java.io.File f = new java.io.File(MS_PATH);
            String js;
            if (f.exists()) {
                js = readText(f);
            } else {
                java.io.InputStream in = ctx.getAssets().open(MS_ASSET);
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bos.write(buf, 0, n);
                }
                in.close();
                js = new String(bos.toByteArray(), "UTF-8");
            }
            org.json.JSONObject root = new org.json.JSONObject(js);
            org.json.JSONObject maps = root.optJSONObject("MapConfigs");
            if (maps != null) {
                java.util.Iterator<String> it = maps.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    org.json.JSONObject m = maps.optJSONObject(k);
                    if (m == null || !m.has("MapScaleConfig")) {
                        continue;
                    }
                    if (k.contains("Large")) {
                        m.put("MapScaleConfig", vLarge);
                    } else if (k.contains("Widget")) {
                        m.put("MapScaleConfig", vMain);
                    }
                }
            }
            f.getParentFile().mkdirs();
            java.io.FileWriter w = new java.io.FileWriter(f, false);
            try {
                w.write(root.toString(2));
            } finally {
                w.close();
            }
            android.util.Log.w("DshEta", "mapScale written: large=" + vLarge + " main=" + vMain);
        } catch (Throwable t) {
            android.util.Log.w("DshEta", "writeMapScale failed", t);
        }
    }
'''
    s = s[:m2.start()] + newwrite + s[m2.end():]
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('amap mapScale main ok')
