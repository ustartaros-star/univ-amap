package com.dsheta;

import android.content.Context;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;

/**
 * 副屏"超速红边呼吸光"镜像层。
 *
 * 触发：native 钩子（libhsl::GuideOperationImpl::SetFullScreenOverSpeed）→ OverspeedSignal
 *   -> fullScreen=1 时显示，=0 时延迟隐藏（防抖，导航刷新间隙不会闪）。
 * 显示位置：副屏（display 1）全屏 overlay:1，中间透明，不挡操作。
 */
public final class RedEdgeOverlay {

    private static final String TAG = "DshEta";
    private static final long HIDE_DELAY_MS = 900L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static RedEdgeView view;
    private static WindowManager wm;
    private static WindowManager.LayoutParams lp;
    private static Display display;
    private static volatile boolean shown = false;
    private static volatile int lastType = 0;

    private static final Runnable HIDE_TASK = new Runnable() {
        @Override
        public void run() {
            hideNow();
        }
    };

    private RedEdgeOverlay() {
    }

    /** 更新红边状态：on=true 显示/刷新；on=false 延迟隐藏。cameraType: 0/1/2。 */
    static void update(final boolean on, final int cameraType) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (on) {
                        showNow(cameraType);
                    } else {
                        MAIN.removeCallbacks(HIDE_TASK);
                        MAIN.postDelayed(HIDE_TASK, HIDE_DELAY_MS);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "redEdge update failed", t);
                }
            }
        });
    }

    static void forceHide() {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                MAIN.removeCallbacks(HIDE_TASK);
                hideNow();
            }
        });
    }

    static boolean isShown() {
        return shown;
    }

    private static void showNow(int cameraType) {
        MAIN.removeCallbacks(HIDE_TASK);
        Context ctx = GuideBridge.appCtx;
        if (ctx == null) {
            return;
        }
        if (!ensureAttached(ctx)) {
            return;
        }
        lastType = cameraType;
        view.setIntensity(cameraType);
        view.startBreath();
        if (!shown) {
            view.setVisibility(android.view.View.VISIBLE);
            shown = true;
            Log.w(TAG, "redEdge show type=" + cameraType + " display="
                    + (display != null ? display.getDisplayId() : -1));
            DshLog.w("RedEdge", "show type=" + cameraType);
        }
    }

    private static void hideNow() {
        if (!shown) {
            return;
        }
        shown = false;
        try {
            if (view != null) {
                view.stopBreath();
                view.setVisibility(android.view.View.GONE);
            }
            Log.w(TAG, "redEdge hide");
            DshLog.w("RedEdge", "hide");
        } catch (Throwable t) {
            Log.w(TAG, "redEdge hide failed", t);
        }
    }

    private static boolean ensureAttached(Context ctx) {
        if (view != null && wm != null) {
            return true;
        }
        try {
            Display d = pickDisplay(ctx);
            if (d == null) {
                Log.w(TAG, "redEdge: no secondary display");
                return false;
            }
            Context displayCtx = ctx.createDisplayContext(d);
            WindowManager w = (WindowManager) displayCtx.getSystemService(Context.WINDOW_SERVICE);
            if (w == null) {
                return false;
            }
            RedEdgeView v = new RedEdgeView(displayCtx);
            v.setVisibility(android.view.View.GONE);
            /* 仪表实际可视区为 1920x610（底部 110px 被饰板遮挡），红边只画在可视区内 */
            int usableH = Math.max(1, d.getHeight() - EtaOverlay.TRIM_BOTTOM_PX);
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    usableH,
                    android.os.Build.VERSION.SDK_INT >= 26
                            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            p.gravity = Gravity.TOP | Gravity.START;
            p.x = 0;
            p.y = 0;
            w.addView(v, p);
            view = v;
            wm = w;
            lp = p;
            display = d;
            Log.w(TAG, "redEdge attached on display " + d.getDisplayId()
                    + " (" + d.getWidth() + "x" + d.getHeight() + " usableH=" + usableH + ")");
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "redEdge attach failed", t);
            return false;
        }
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
