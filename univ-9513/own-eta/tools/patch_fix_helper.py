import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = io.open(p, encoding='utf-8').read()

helper = """
    /** 发 10116 小屏/全屏切换，促使 HMI 用新配置重建副屏。 */
    private static void postScreenRefresh(final android.content.Context ctx) {
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                sendExtScreen(ctx, 1);
            }
        }, 400L);
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                sendExtScreen(ctx, 2);
            }
        }, 1200L);
    }

    private static void sendExtScreen(android.content.Context ctx, int mode) {
        try {
            android.content.Intent i = new android.content.Intent(
                    "AUTONAVI_STANDARD_BROADCAST_RECV");
            i.setPackage("com.autonavi.amapauto");
            i.putExtra("KEY_TYPE", 10116);
            i.putExtra("EXTSCREEN_OPERATE_TYPE", 0);
            i.putExtra("EXTSCREEN_WINDOW_INFO", 1001);
            i.putExtra("EXTSCREEN_MODE_INFO", mode);
            ctx.sendBroadcast(i);
            android.util.Log.w(TAG, "extscreen mode=" + mode);
        } catch (Throwable t) {
            android.util.Log.w(TAG, "extscreen failed", t);
        }
    }

"""

if 'private static void postScreenRefresh' not in s:
    idx = s.find('    private static void writeScaleFile(int v) {')
    assert idx > 0
    s = s[:idx] + helper + s[idx:]
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('helper inserted')
else:
    print('helper exists')
