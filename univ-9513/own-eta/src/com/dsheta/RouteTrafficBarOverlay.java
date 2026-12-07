package com.dsheta;

import android.content.Context;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/**
 * 副屏「全程路况条」悬浮层（自绘，样式对齐主屏右侧竖条）。
 * 数据：TmcBridge（AndroidProtocolExe.sendTmcSegment）。
 * 位置/宽高/车标颜色来自 EtaConfig.tmc*；默认仪表左侧垂直居中。
 */
final class RouteTrafficBarOverlay {

    private static final String TAG = "DshEta";

    private static WindowManager wm;
    private static RouteTrafficBarView view;
    private static Display display;
    private static WindowManager.LayoutParams lp;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile long lastDataAt = 0L;
    private static final long STALE_MS = 6000L;

    private static int[] lastStatus = new int[0];
    private static float[] lastPercent = new float[0];
    private static int lastTotal = 0;
    private static int lastFinish = 0;
    private static boolean hasData = false;

    private RouteTrafficBarOverlay() {
    }

    /** 窗口 x：车标圆比条宽，窗口两侧多出 (winW-barW)/2，这里反向偏移让“条”仍在 tmcX。 */
    private static int windowX() {
        int winW = RouteTrafficBarView.windowWidthFor(EtaConfig.tmcW, EtaConfig.tmcH);
        return EtaConfig.tmcX - (winW - EtaConfig.tmcW) / 2;
    }

    /** 窗口 y：车标圆在柱底/柱顶会上下外溢，这里反向偏移让“条”仍在 tmcY。 */
    private static int windowY() {
        return EtaConfig.tmcY - RouteTrafficBarView.windowPadY(EtaConfig.tmcW, EtaConfig.tmcH);
    }

    /** TMC 分段数据更新（主线程）。 */
    static void update(final int[] status, final float[] percent, final int[] distance,
                       final int total, final int finish) {
        try {
            if (OverlayControl.suppressed) {
                return;
            }
            if (Looper.myLooper() != Looper.getMainLooper()) {
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        update(status, percent, distance, total, finish);
                    }
                });
                return;
            }
            if (!EtaConfig.tmcShow) {
                hide();
                return;
            }
            lastStatus = status == null ? new int[0] : status;
            lastPercent = percent == null ? new float[0] : percent;
            lastTotal = total;
            lastFinish = finish;
            hasData = lastStatus.length > 0 && lastTotal > 0;
            lastDataAt = System.currentTimeMillis();
            Context ctx = GuideBridge.appCtx;
            if (ctx == null) {
                return;
            }
            if (!ensureAttached(ctx)) {
                return;
            }
            final RouteTrafficBarView v = view;
            if (v == null) {
                return;
            }
            v.setBarSize(EtaConfig.tmcW, EtaConfig.tmcH);
            v.setMarkerColors(EtaConfig.tmcMarkBg, EtaConfig.tmcMarkFg);
            try {
                int nx = windowX();
                int ny = windowY();
                if (lp != null && (lp.x != nx || lp.y != ny)) {
                    lp.x = nx;
                    lp.y = ny;
                    wm.updateViewLayout(v, lp);
                }
            } catch (Throwable ignore) {
            }
            v.setData(lastStatus, lastPercent, lastTotal, lastFinish);
            v.setVisibility(View.VISIBLE);
            scheduleStaleCheck();
        } catch (Throwable t) {
            Log.w(TAG, "tmc bar update failed", t);
        }
    }

    private static void scheduleStaleCheck() {
        MAIN.removeCallbacks(STALE_TASK);
        MAIN.postDelayed(STALE_TASK, STALE_MS + 500L);
    }

    private static final Runnable STALE_TASK = new Runnable() {
        @Override
        public void run() {
            if (System.currentTimeMillis() - lastDataAt > STALE_MS) {
                hide();
            }
        }
    };

    static void hide() {
        try {
            hasData = false;
            final RouteTrafficBarView v = view;
            if (v != null && v.getVisibility() != View.GONE) {
                v.setVisibility(View.GONE);
            }
        } catch (Throwable ignore) {
        }
    }

    /** 调参应用后：更新位置/宽高/颜色。 */
    static void applyConfig() {
        if (!EtaConfig.tmcShow) {
            hide();
            return;
        }
        try {
            RouteTrafficBarView v = view;
            WindowManager w = wm;
            WindowManager.LayoutParams p = lp;
            if (v == null || w == null || p == null) {
                return;
            }
            p.x = windowX();
            p.y = windowY();
            v.setBarSize(EtaConfig.tmcW, EtaConfig.tmcH);
            v.setMarkerColors(EtaConfig.tmcMarkBg, EtaConfig.tmcMarkFg);
            if (hasData) {
                v.setData(lastStatus, lastPercent, lastTotal, lastFinish);
                v.setVisibility(View.VISIBLE);
            }
            try {
                w.updateViewLayout(v, p);
            } catch (Throwable t) {
                Log.w(TAG, "tmc bar updateViewLayout failed", t);
            }
            Log.w(TAG, "tmc cfg x=" + EtaConfig.tmcX + " y=" + EtaConfig.tmcY
                    + " w=" + EtaConfig.tmcW + " h=" + EtaConfig.tmcH);
        } catch (Throwable t) {
            Log.w(TAG, "tmc bar applyConfig failed", t);
        }
    }

    /* v303：一键隐藏（不绘制） */
    static void setSuppressed(boolean on) {
        if (on) {
            detach();
        }
    }

    private static void detach() {
        try {
            final RouteTrafficBarView v = view;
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
        hasData = false;
    }

    private static boolean ensureAttached(Context appCtx) {
        if (view != null && wm != null) {
            return true;
        }
        if (OverlayControl.suppressed) {
            return false;
        }
        try {
            Display d = pickDisplay(appCtx);
            if (d == null) {
                return false;
            }
            Context displayCtx = appCtx.createDisplayContext(d);
            WindowManager w = (WindowManager) displayCtx.getSystemService(Context.WINDOW_SERVICE);
            if (w == null) {
                return false;
            }
            RouteTrafficBarView v = new RouteTrafficBarView(displayCtx);
            v.setBarSize(EtaConfig.tmcW, EtaConfig.tmcH);
            v.setMarkerColors(EtaConfig.tmcMarkBg, EtaConfig.tmcMarkFg);
            v.setVisibility(View.GONE);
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
            p.x = windowX();
            p.y = windowY();
            w.addView(v, p);
            view = v;
            wm = w;
            lp = p;
            display = d;
            Log.w(TAG, "tmc bar attached display " + d.getDisplayId()
                    + " (" + d.getWidth() + "x" + d.getHeight() + ") x=" + p.x + " y=" + p.y
                    + " w=" + EtaConfig.tmcW + " h=" + EtaConfig.tmcH);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "tmc bar attach failed", t);
            return false;
        }
    }

    private static Display pickDisplay(Context ctx) {
        try {
            DisplayManager dm = (DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
            if (dm == null) {
                return null;
            }
            Display[] displays = dm.getDisplays();
            Display best = null;
            for (Display d : displays) {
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
            Log.w(TAG, "tmc bar pickDisplay failed", t);
            return null;
        }
    }
}
