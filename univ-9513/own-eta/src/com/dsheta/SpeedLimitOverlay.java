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
 * 副屏「限速 + 当前道路」卡悬浮层。
 * 数据：导航广播 LIMITED_SPEED/CUR_ROAD_NAME；巡航/非导航时由 GuideBridge 回调补充。
 * 位置/缩放来自 EtaConfig.limX/limY/limScale；默认副屏底部居中。
 */
final class SpeedLimitOverlay {

    private static final String TAG = "DshEta";

    private static WindowManager wm;
    private static SpeedLimitView view;
    private static Display display;
    private static WindowManager.LayoutParams lp;

    private static int speed = 0;
    private static String road = "";
    private static volatile long lastDataAt = 0L;
    private static int lastW = -1;
    private static int lastH = -1;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private SpeedLimitOverlay() {
    }

    static void update(final int speedLimit, final String roadName) {
        try {
            if (OverlayControl.suppressed) {
                return;
            }
            if (Looper.myLooper() != Looper.getMainLooper()) {
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        update(speedLimit, roadName);
                    }
                });
                return;
            }
            int sp = Math.max(0, speedLimit);
            String rd = roadName == null ? "" : roadName.trim();
            if (sp == 0 && rd.length() == 0) {
                hide();
                return;
            }
            speed = sp;
            road = rd;
            lastDataAt = System.currentTimeMillis();
            Context ctx = GuideBridge.appCtx;
            if (ctx == null) {
                return;
            }
            if (!ensureAttached(ctx)) {
                return;
            }
            render();
        } catch (Throwable t) {
            Log.w(TAG, "speed limit update failed", t);
        }
    }

    /** 来自进程内回调（巡航也可能有数据）：只补充有值的字段，不清空已有数据。 */
    static void updatePartial(int speedLimit, String roadName) {
        if (speedLimit <= 0 && (roadName == null || roadName.trim().length() == 0)) {
            return;
        }
        update(speedLimit > 0 ? speedLimit : speed,
                roadName != null && roadName.trim().length() > 0 ? roadName.trim() : road);
    }

    private static void render() {
        if (OverlayControl.suppressed) {
            return;
        }
        final SpeedLimitView v = view;
        if (v == null) {
            return;
        }
        v.post(new Runnable() {
            @Override
            public void run() {
                SpeedLimitView vv = view;
                if (vv == null) {
                    return;
                }
                vv.setData(speed, road);
                vv.setVisibility(View.VISIBLE);
            }
        });
        v.postDelayed(new Runnable() {
            @Override
            public void run() {
                centerAndClamp();
            }
        }, 60L);
    }

    static void hide() {
        try {
            final SpeedLimitView v = view;
            if (v != null && v.getVisibility() != View.GONE) {
                v.setVisibility(View.GONE);
            }
        } catch (Throwable ignore) {
        }
    }

    /** 调参应用后：更新位置与缩放。 */
    static void applyConfig() {
        if (!EtaConfig.limShow) {
            hide();
            return;
        }
        try {
            SpeedLimitView v = view;
            WindowManager w = wm;
            WindowManager.LayoutParams p = lp;
            if (v == null || w == null || p == null) {
                return;
            }
            v.setScale(EtaConfig.limScale);
            v.setAlpha(EtaConfig.limAlpha / 255f);
            v.setColors(EtaConfig.limFgColor, EtaConfig.limBgColor);
            try {
                w.updateViewLayout(v, p);
            } catch (Throwable t) {
                Log.w(TAG, "speed limit updateViewLayout failed", t);
            }
            Log.w(TAG, "speed limit config applied x=" + EtaConfig.limX + " y="
                    + EtaConfig.limY + " scale=" + EtaConfig.limScale);
            v.postDelayed(new Runnable() {
                @Override
                public void run() {
                    centerAndClamp();
                }
            }, 60L);
        } catch (Throwable t) {
            Log.w(TAG, "speed limit applyConfig failed", t);
        }
    }

    /**
     * 调参坐标以卡片「中心点」为参考：
     *   左上角 = 中心点 - (宽/高)/2，然后贴边钳制到可用区域。
     * 卡片宽度随内容（限速位数/路名长度）变化，所以每次刷新都重新计算。
     */
    private static void centerAndClamp() {
        try {
            SpeedLimitView v = view;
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
            int nx = EtaConfig.limX - cw / 2;
            int ny = EtaConfig.limY - ch / 2;
            nx = clamp(nx, 0, Math.max(0, dw - cw));
            ny = clamp(ny, 0, Math.max(0, usableH - ch));
            boolean sizeChanged = (cw != lastW || ch != lastH);
            if (sizeChanged || nx != p.x || ny != p.y) {
                p.x = nx;
                p.y = ny;
                lastW = cw;
                lastH = ch;
                try {
                    w.updateViewLayout(v, p);
                } catch (Throwable t) {
                    Log.w(TAG, "speed limit center update failed", t);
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
            SpeedLimitView v = new SpeedLimitView(displayCtx);
            v.setScale(EtaConfig.limScale);
            v.setAlpha(EtaConfig.limAlpha / 255f);
            v.setColors(EtaConfig.limFgColor, EtaConfig.limBgColor);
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
            Log.w(TAG, "speed limit card attached on display " + d.getDisplayId()
                    + " (" + d.getWidth() + "x" + d.getHeight() + ")");
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "speed limit attach failed", t);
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
