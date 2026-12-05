package com.dsheta;

import android.content.Context;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/**
 * 副屏「服务区预告」卡悬浮层（主屏同款绿底两行）。
 * 数据：广播 SAPA_NAME/SAPA_DIST、NEXT_SAPA_NAME/NEXT_SAPA_DIST；
 * 巡航/进程内回调由 GuideBridge 补充。
 * 位置以卡片左上角为参考；可用区 1920x610 自动贴边。
 */
final class ServiceAreaOverlay {

    private static final String TAG = "DshEta";

    private static WindowManager wm;
    private static ServiceAreaView view;
    private static Display display;
    private static WindowManager.LayoutParams lp;
    private static int lastW = -1;
    private static int lastH = -1;

    private static String layoutKey = "";
    private static String name1Prev = "";
    private static String name2Prev = "";
    private static boolean build1;
    private static boolean build2;
    private static int[] fac1;
    private static int[] fac2;
    private static String name1 = "";
    private static String dist1 = "";
    private static String name2 = "";
    private static String dist2 = "";

    private ServiceAreaOverlay() {
    }


    private static final java.util.regex.Pattern DIST_RE =
            java.util.regex.Pattern.compile("^(\\d+(?:\\.\\d+)?)公里$");

    private static String normDist(String d) {
        if (d == null || d.length() == 0) {
            return "";
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(\\d+(?:\\.\\d+)?)公里$").matcher(d);
        if (m.matches()) {
            try {
                double v = Double.parseDouble(m.group(1));
                return String.format(java.util.Locale.US, "%.1f公里", v);
            } catch (Throwable ignore) {
                return d;
            }
        }
        return d;
    }

    static void update(Context appCtx, String n1, String d1, String n2, String d2) {
        update(appCtx, n1, d1, n2, d2, null, null);
    }

    static void update(Context appCtx, String n1, String d1, String n2, String d2,
                       int[] facilities1, int[] facilities2) {
        update(appCtx, n1, d1, n2, d2, facilities1, facilities2, false, false);
    }

    static void update(Context appCtx, String n1, String d1, String n2, String d2,
                       int[] facilities1, int[] facilities2,
                       boolean building1, boolean building2) {
        try {
            if (OverlayControl.suppressed) {
                return;
            }
            Context ctx = appCtx != null ? appCtx : GuideBridge.appCtx;
            if (ctx == null) {
                return;
            }
            name1 = n1 == null ? "" : n1.trim();
            dist1 = d1 == null ? "" : d1.trim();
            name2 = n2 == null ? "" : n2.trim();
            dist2 = d2 == null ? "" : d2.trim();
            // 设施/建设状态只允许被“有值的数据”覆盖；null 不清空（避免其它更新路径把图标闪没）
            if (!name1.equals(name1Prev) || !name2.equals(name2Prev)) {
                fac1 = null;
                fac2 = null;
                build1 = false;
                build2 = false;
                name1Prev = name1;
                name2Prev = name2;
            }
            if (facilities1 != null) {
                fac1 = facilities1;
            }
            if (facilities2 != null) {
                fac2 = facilities2;
            }
            if (building1) {
                build1 = true;
            }
            if (building2) {
                build2 = true;
            }
            if (name1.length() == 0 && name2.length() == 0) {
                hide();
                return;
            }
            if (!ensureAttached(ctx)) {
                return;
            }
            render();
        } catch (Throwable t) {
            Log.w(TAG, "service area update failed", t);
        }
    }

    /** 只补充有值的行，不清空已有数据（用于进程内回调）。 */
    static void updatePartial(String n1, String d1, String n2, String d2) {
        String a = n1 == null ? "" : n1.trim();
        String b = n2 == null ? "" : n2.trim();
        if (a.length() == 0 && b.length() == 0) {
            return;
        }
        update(GuideBridge.appCtx,
                a.length() > 0 ? a : name1,
                dist1,
                b.length() > 0 ? b : name2,
                dist2);
    }

    private static void render() {
        if (OverlayControl.suppressed) {
            return;
        }
        final ServiceAreaView v = view;
        if (v == null) {
            return;
        }
        v.post(new Runnable() {
            @Override
            public void run() {
                ServiceAreaView vv = view;
                if (vv == null) {
                    return;
                }
                vv.setData(name1, dist1, name2, dist2, fac1, fac2, build1, build2);
                if (vv.getVisibility() != View.VISIBLE) {
                    vv.setVisibility(View.VISIBLE);
                }
            }
        });
        String key = name1 + "\u0001" + name2 + "\u0001" + (fac1 == null ? "-" : fac1.length)
                + "\u0001" + (fac2 == null ? "-" : fac2.length);
        if (!key.equals(layoutKey)) {
            layoutKey = key;
            v.postDelayed(new Runnable() {
                @Override
                public void run() {
                    centerAndClamp();
                }
            }, 60L);
        }
    }

    static void hide() {
        try {
            final ServiceAreaView v = view;
            if (v != null && v.getVisibility() != View.GONE) {
                v.setVisibility(View.GONE);
            }
        } catch (Throwable ignore) {
        }
    }

    static void applyConfig() {
        try {
            ServiceAreaView v = view;
            WindowManager w = wm;
            if (v == null || w == null || lp == null) {
                return;
            }
            try {
            v.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        } catch (Throwable ignore) {
        }
        v.setStyle(EtaConfig.srvFg, EtaConfig.srvBg, EtaConfig.srvAlpha);
        v.setScale(EtaConfig.srvScale);
            centerAndClamp();
            Log.w(TAG, "service area config applied center=" + EtaConfig.srvX + ","
                    + EtaConfig.srvY + " scale=" + EtaConfig.srvScale);
        } catch (Throwable t) {
            Log.w(TAG, "service area applyConfig failed", t);
        }
    }

    private static void centerAndClamp() {
        try {
            ServiceAreaView v = view;
            WindowManager w = wm;
            WindowManager.LayoutParams p = lp;
            if (v == null || w == null || p == null) {
                return;
            }
            int dw = display != null ? display.getWidth() : 1920;
            int dh = display != null ? display.getHeight() : 720;
            int usableH = Math.max(1, dh - EtaOverlay.TRIM_BOTTOM_PX);
            int cw = v.getWidth();
            int ch = v.getHeight();
            if (cw <= 0 || ch <= 0) {
                return;
            }
            int nx = clamp(EtaConfig.srvX, 0, Math.max(0, dw - cw));
            int ny = clamp(EtaConfig.srvY, 0, Math.max(0, usableH - ch));
            boolean sizeChanged = (cw != lastW || ch != lastH);
            if (sizeChanged || nx != p.x || ny != p.y) {
                p.x = nx;
                p.y = ny;
                lastW = cw;
                lastH = ch;
                try {
                    w.updateViewLayout(v, p);
                } catch (Throwable t) {
                    Log.w(TAG, "service area layout update failed", t);
                }
            }
        } catch (Throwable ignore) {
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static boolean ensureAttached(Context ctx) {
        if (OverlayControl.suppressed) {
            return false;
        }
        if (view != null && wm != null) {
            return true;
        }
        try {
            Display d = pickDisplay(ctx);
            if (d == null) {
                return false;
            }
            Context displayCtx = ctx.createDisplayContext(d);
            WindowManager w = (WindowManager) displayCtx.getSystemService(Context.WINDOW_SERVICE);
            if (w == null) {
                return false;
            }
            ServiceAreaView v = new ServiceAreaView(displayCtx);
            v.setScale(EtaConfig.srvScale);
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    Build.VERSION.SDK_INT >= 26
                            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            p.gravity = Gravity.TOP | Gravity.START;
            p.x = 0;
            p.y = 0;
            w.addView(v, p);
            view = v;
            wm = w;
            lp = p;
            display = d;
            v.setStyle(EtaConfig.srvFg, EtaConfig.srvBg, EtaConfig.srvAlpha);
            v.setScale(EtaConfig.srvScale);   /* ensureAttachedStyle */
            Log.w(TAG, "service area card attached on display " + d.getDisplayId()
                    + " (" + d.getWidth() + "x" + d.getHeight() + ")");
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "service area attach failed", t);
            return false;
        }
    }

    /* v303：一键隐藏（不绘制）：把窗口从 WindowManager 移除并释放视图。 */
    static void setSuppressed(boolean on) {
        if (on) {
            detach();
        }
    }

    private static void detach() {
        try {
            final View v = view;
            final WindowManager w = wm;
            if (v != null && w != null) {
                w.removeViewImmediate(v);
            }
        } catch (Throwable ignore) {
        }
        view = null;
        wm = null;
        lp = null;
        display = null;
    }

    private static Display pickDisplay(Context ctx) {
        try {
            DisplayManager dm = (DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
            if (dm == null) {
                return null;
            }
            Display best = null;
            for (Display d : dm.getDisplays()) {
                if (d.getDisplayId() == Display.DEFAULT_DISPLAY) {
                    continue;
                }
                if (d.getState() != Display.STATE_ON) {
                    continue;
                }
                best = d;
                if (d.getDisplayId() == 1) {
                    break;
                }
            }
            return best;
        } catch (Throwable t) {
            return null;
        }
    }
}
