import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def rd(p):
    return io.open(p, encoding='utf-8').read()


def wr(p, s):
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)


# ---------- 高德侧：应用后请求重启 ----------
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = rd(p)
if 'restartAmap' not in s:
    s = s.replace('    static final String EX_MAP_SCALE = "mapScale";',
                  '    static final String EX_MAP_SCALE = "mapScale";\n'
                  '    static final String EX_RESTART = "restartAmap";', 1)
    anchor = '        if (CMD_APPLY.equals(cmd) || CMD_RESET.equals(cmd) || CMD_QUERY.equals(cmd)) {\n            sendState(context);\n        }'
    assert anchor in s
    new = '''        if (CMD_APPLY.equals(cmd) || CMD_RESET.equals(cmd) || CMD_QUERY.equals(cmd)) {
            sendState(context);
        }
        if (CMD_APPLY.equals(cmd) && intent.getBooleanExtra(EX_RESTART, false)
                && restartScheduled.compareAndSet(false, true)) {
            requestRestart(context);
        }'''
    s = s.replace(anchor, new, 1)
    helper = '''
    private static final java.util.concurrent.atomic.AtomicBoolean restartScheduled =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    /** 通知调参器准备重启，然后自杀进程（调参器前台会自动重新拉起高德）。 */
    private static void requestRestart(final android.content.Context context) {
        try {
            android.content.Intent r = new android.content.Intent("com.dsheta.RESTART_AMAP");
            r.setPackage("com.dsheta.tuner");
            context.sendBroadcast(r);
            android.util.Log.w("DshEta", "restartAmap requested, killing in 600ms");
        } catch (Throwable t) {
            android.util.Log.w("DshEta", "restartAmap broadcast failed", t);
        }
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    android.os.Process.killProcess(android.os.Process.myPid());
                } catch (Throwable ignore) {
                }
            }
        }, 600L);
    }
'''
    idx = s.find('    /** 读取当前覆盖配置里的 MapScaleConfig')
    assert idx > 0
    s = s[:idx] + helper + '\n' + s[idx:]
    wr(p, s)
    print('amap restart hook ok')

# ---------- 调参器：其它设置按钮文案 + 重启接收 ----------
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = rd(p)
if 'RESTART_AMAP' not in s:
    # 1) 标志字段
    s = s.replace('    private int mapScale = 15;',
                  '    private int mapScale = 15;\n'
                  '    private boolean restartRequested = false;\n'
                  '    private BroadcastReceiver restartRx;', 1)
    # 2) sendCfg 带 restartAmap
    m = re.search(r'(    private void sendCfg\(String cmd\) \{.*?i\.putExtra\("mapScale", mapScale\);)', s, re.S)
    assert m, 'sendCfg'
    s = s.replace(m.group(1), m.group(1) + '\n        i.putExtra("restartAmap", restartRequested);\n'
                  '        restartRequested = false;', 1)
    # 3) 其它设置按钮文案 + 置标记
    s = s.replace('''        buttons.addView(button("应用", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCfg("apply");
            }
        }), rowParams());
        buttons.addView(button("DPI恢复默认"''','''        buttons.addView(button("应用（将重启高德）", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                restartRequested = true;
                sendCfg("apply");
            }
        }), rowParams());
        buttons.addView(button("DPI恢复默认"''', 1)
    # 4) 注册接收器：在 buildContent 之前插入 onCreate 钩子较麻烦，直接在构造后注册 —— 用 addContentView 时机
    s = s.replace('''    private void buildContent() {''','''    private void registerRestartReceiver() {
        if (restartRx != null) {
            return;
        }
        restartRx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                status("高德已重启配置，正在重新打开…");
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    Intent it = new Intent();
                                    it.setClassName("com.autonavi.amapauto",
                                            "com.autonavi.auto.remote.fill.UsbFillActivity");
                                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                    startActivity(it);
                                } catch (Throwable ignore) {
                                }
                            }
                        }, 1300L);
            }
        };
        registerReceiver(restartRx, new IntentFilter("com.dsheta.RESTART_AMAP"));
    }

    private void buildContent() {''', 1)
    # 5) 在 onCreate 尾部调用注册（找 onCreate 结束前的最后一行）
    m2 = re.search(r'(public void onCreate\(android\.os\.Bundle savedInstanceState\) \{.*?)(\n    \})', s, re.S)
    if m2:
        s = s[:m2.start(2)] + '\n        registerRestartReceiver();' + s[m2.start(2):]
        print('register in onCreate')
    wr(p, s)
    print('tuner restart ok')
