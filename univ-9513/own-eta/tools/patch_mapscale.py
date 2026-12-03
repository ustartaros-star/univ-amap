import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def rd(p):
    return io.open(p, encoding='utf-8').read()


def wr(p, s):
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)


# ---------- EtaBootstrap: mapScale 写入 /sdcard 覆盖配置 ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = rd(p)
if 'EX_MAP_SCALE' not in s:
    s = s.replace('    static final String EX_DPI_INST = "dpiInst";',
                  '    static final String EX_DPI_INST = "dpiInst";\n'
                  '    static final String EX_MAP_SCALE = "mapScale";', 1)
    old = '            EtaConfig.applyDpi(context, dMain, dInst);'
    assert old in s
    s = s.replace(old, old + '\n'
                  '            int mScale = intent.getIntExtra(EX_MAP_SCALE, -100);\n'
                  '            if (mScale != -100) {\n'
                  '                writeMapScale(context, mScale);\n'
                  '            }', 1)
    anchor = '            i.putExtra(EX_DPI_INST, EtaConfig.dpiInst);'
    if anchor in s and 'EX_MAP_SCALE' not in s.split('putExtra(EX_DPI_INST')[1][:120]:
        s = s.replace(anchor, anchor + '\n            i.putExtra(EX_MAP_SCALE, readMapScale());', 1)
    helper = '''
    private static final String MS_PATH = "/sdcard/amapauto9/res/HmiRes/MultipleScreen.json";
    private static final String MS_ASSET = "res/HmiRes/MultipleScreen.json";

    /** 读取当前覆盖配置里的 MapScaleConfig（取第一个 Large 配置，失败返回 15）。 */
    public static int readMapScale() {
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
                    if (k.contains("Large")) {
                        return maps.optJSONObject(k).optInt("MapScaleConfig", 15);
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        return 15;
    }

    /** 写入覆盖配置：把 Large 系列 MapConfigs 的 MapScaleConfig 改为 value（0=恢复默认 15）。 */
    public static void writeMapScale(android.content.Context ctx, int value) {
        int v = value <= 0 ? 15 : Math.max(5, Math.min(20, value));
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
                    if (k.contains("Large")) {
                        org.json.JSONObject m = maps.optJSONObject(k);
                        if (m != null && m.has("MapScaleConfig")) {
                            m.put("MapScaleConfig", v);
                        }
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
            android.util.Log.w("DshEta", "mapScale written: " + v + " -> " + MS_PATH);
        } catch (Throwable t) {
            android.util.Log.w("DshEta", "writeMapScale failed", t);
        }
    }

    private static String readText(java.io.File f) throws Exception {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }
'''
    idx = s.find('    private static final String MS_PATH')  # placeholder never
    anchor2 = '    /** 供 MapSurfaceView.getMapSurfaceDpi 调用'
    assert anchor2 in s
    s = s.replace(anchor2, helper + '\n' + anchor2, 1)
    wr(p, s)
    print('EtaBootstrap mapScale ok')

# ---------- Tuner: 其它设置加入视野级别 ----------
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = rd(p)
if 'mapScale' not in s:
    s = s.replace('    private int dpiInst = 0;',
                  '    private int dpiInst = 0;\n    private int mapScale = 15;', 1)
    s = s.replace('        dpiInst = intent.getIntExtra("dpiInst", dpiInst);',
                  '        dpiInst = intent.getIntExtra("dpiInst", dpiInst);\n'
                  '        mapScale = intent.getIntExtra("mapScale", mapScale);', 1)
    s = s.replace('        i.putExtra("dpiInst", dpiInst);',
                  '        i.putExtra("dpiInst", dpiInst);\n        i.putExtra("mapScale", mapScale);', 1)
    # 其它设置面板加第三个滑杆（复用 sbScale/tvScale）
    s = s.replace('''        tvY = new TextView(this);
        sbY = addSliderRow(panel, "仪表盘（飞屏）DPI", 0, 480, tvY);
        contentBox.addView(panel);''','''        tvY = new TextView(this);
        sbY = addSliderRow(panel, "仪表盘（飞屏）DPI", 0, 480, tvY);
        tvScale = new TextView(this);
        sbScale = addSliderRow(panel, "仪表视野级别（5~20）", 5, 20, tvScale);
        contentBox.addView(panel);''', 1)
    s = s.replace('''        sbX.setOnSeekBarChangeListener(l);
        sbY.setOnSeekBarChangeListener(l);

        LinearLayout buttons''','''        sbX.setOnSeekBarChangeListener(l);
        sbY.setOnSeekBarChangeListener(l);
        sbScale.setOnSeekBarChangeListener(l);

        LinearLayout buttons''', 1)
    # captureCurrent OTHER 分支
    s = s.replace('''        if (CMP_OTHER.equals(selected)) {
            dpiMain = x;
            dpiInst = y;
            return;
        }''','''        if (CMP_OTHER.equals(selected)) {
            dpiMain = x;
            dpiInst = y;
            if (sbScale != null) {
                mapScale = sbScale.getProgress();
            }
            return;
        }''', 1)
    # refreshSliders OTHER 分支
    s = s.replace('''            sbX.setProgress(clamp(dpiMain, 0, X_MAX));
            sbY.setProgress(clamp(dpiInst, 0, Y_MAX));''','''            sbX.setProgress(clamp(dpiMain, 0, X_MAX));
            sbY.setProgress(clamp(dpiInst, 0, Y_MAX));
            if (sbScale != null) {
                sbScale.setProgress(clamp(mapScale, 5, 20));
            }''', 1)
    # syncLabels OTHER 分支：视野级别
    s = s.replace('''        if (CMP_OTHER.equals(selected)) {
            return;
        }''','''        if (CMP_OTHER.equals(selected)) {
            if (tvScale != null && sbScale != null) {
                tvScale.setText(String.valueOf(sbScale.getProgress()));
            }
            return;
        }''', 1)
    # DPI恢复默认按钮也把视野恢复 15
    s = s.replace('''                sbX.setProgress(0);
                sbY.setProgress(0);
                dpiMain = 0;
                dpiInst = 0;
                sendCfg("apply");''','''                sbX.setProgress(0);
                sbY.setProgress(0);
                if (sbScale != null) {
                    sbScale.setProgress(15);
                }
                dpiMain = 0;
                dpiInst = 0;
                mapScale = 15;
                sendCfg("apply");''', 1)
    wr(p, s)
    print('tuner mapScale ok')
