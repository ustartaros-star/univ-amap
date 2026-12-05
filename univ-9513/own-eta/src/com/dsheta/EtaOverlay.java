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
 * 在副屏（仪表投屏 Display）上创建我们自己的 ETA 悬浮层。
 * 顶层窗口 TYPE_APPLICATION_OVERLAY（高德已声明 SYSTEM_ALERT_WINDOW）。
 * 位置/缩放来自 EtaConfig（调参 App 可改，应用后立即生效并持久化）。
 *
 * 边界兜底：仪表实际可用区域为 1920x610（底部 110px 被车机饰板遮挡），
 * 每次数据/配置变化后都会按实际卡片尺寸自动贴边，防止超出可视区。
 */
public final class EtaOverlay {

    private static final String TAG = "DshEta";

    /** 仪表底部被饰板遮挡的高度（px）。 */
    static final int TRIM_BOTTOM_PX = 110;

    private static WindowManager wm;
    private static EtaView view;
    private static Display display;
    private static WindowManager.LayoutParams lp;

    private EtaOverlay() {
    }

    static void update(Context appCtx, int remainDis, String etaText, String road) {
        try {
            if (OverlayControl.suppressed) {
                return;
            }
            if (!ensureAttached(appCtx)) {
                return;
            }
            final EtaView v = view;
            if (v == null) {
                return;
            }
            v.setData(remainDis, etaText, road);
            v.setVisibility(View.VISIBLE);
            if (!v.isLaidOut()) {
                v.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override
                    public void onLayoutChange(View vv, int l, int t, int r, int b,
                                               int ol, int ot, int or, int ob) {
                        vv.removeOnLayoutChangeListener(this);
                        clampToDisplay();
                    }
                });
            } else {
                clampToDisplay();
            }
        } catch (Throwable t) {
            Log.w(TAG, "update failed", t);
        }
    }

    static void hide() {
        try {
            final EtaView v = view;
            if (v != null && v.getVisibility() != View.GONE) {
                v.setVisibility(View.GONE);
            }
        } catch (Throwable ignore) {
        }
    }

    /** 调参应用后：更新窗口位置与视图缩放（不需要重建窗口）。 */
    static void applyConfig() {
        if (!EtaConfig.etaShow) {
            hide();
            return;
        }
        try {
            EtaView v = view;
            WindowManager w = wm;
            WindowManager.LayoutParams p = lp;
            if (v == null || w == null || p == null) {
                return;
            }
            p.x = EtaConfig.x;
            p.y = EtaConfig.y;
            v.setScale(EtaConfig.scale);
            v.setAlpha(EtaConfig.alpha / 255f);
            v.setColors(EtaConfig.fgColor, EtaConfig.bgColor);
            try {
                w.updateViewLayout(v, p);
            } catch (Throwable t) {
                Log.w(TAG, "updateViewLayout failed", t);
            }
            Log.w(TAG, "config applied x=" + EtaConfig.x + " y=" + EtaConfig.y
                    + " scale=" + EtaConfig.scale);
            v.postDelayed(new Runnable() {
                @Override
                public void run() {
                    clampToDisplay();
                }
            }, 60L);
        } catch (Throwable t) {
            Log.w(TAG, "applyConfig failed", t);
        }
    }

    /**
     * 按卡片实际尺寸做边界钳制：卡必须完整落在 1920 x (720-110) 区域内。
     * 注意：钳制只影响窗口位置，不回写配置；用户配置值保持不变，
     * 信息变短/缩放变小后会自动回到用户设定的位置。
     */
    private static void clampToDisplay() {
        try {
            EtaView v = view;
            WindowManager w = wm;
            WindowManager.LayoutParams p = lp;
            if (v == null || w == null || p == null) {
                return;
            }
            int dw = display != null ? display.getWidth() : 1920;
            int dh = display != null ? display.getHeight() : 720;
            int usableH = Math.max(1, dh - TRIM_BOTTOM_PX);
            int cw = v.getWidth();
            int ch = v.getHeight();
            if (cw <= 0 || ch <= 0) {
                return;
            }
            int maxX = Math.max(0, dw - cw);
            int maxY = Math.max(0, usableH - ch);
            int nx = clamp(EtaConfig.x, 0, maxX);
            int ny = clamp(EtaConfig.y, 0, maxY);
            boolean changed = (nx != p.x) || (ny != p.y);
            if (changed) {
                p.x = nx;
                p.y = ny;
                try {
                    w.updateViewLayout(v, p);
                } catch (Throwable t) {
                    Log.w(TAG, "clamp updateViewLayout failed", t);
                }
                Log.w(TAG, "clamped to display: cfg(" + EtaConfig.x + "," + EtaConfig.y
                        + ") size(" + cw + "x" + ch + ") -> (" + nx + "," + ny
                        + ") max(" + maxX + "," + maxY + ")");
            }
        } catch (Throwable t) {
            Log.w(TAG, "clamp failed", t);
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static boolean ensureAttached(Context appCtx) {
        if (OverlayControl.suppressed) {
            return false;
        }
        if (view != null && wm != null) {
            return true;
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
            EtaView v = new EtaView(displayCtx);
            v.setScale(EtaConfig.scale);
            v.setAlpha(EtaConfig.alpha / 255f);
            v.setColors(EtaConfig.fgColor, EtaConfig.bgColor);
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
            p.x = EtaConfig.x;
            p.y = EtaConfig.y;
            w.addView(v, p);
            view = v;
            wm = w;
            lp = p;
            display = d;
            Log.w(TAG, "overlay attached on display " + d.getDisplayId()
                    + " (" + d.getWidth() + "x" + d.getHeight() + ") x=" + p.x + " y=" + p.y);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "attach failed", t);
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
            Log.w(TAG, "pickDisplay failed", t);
            return null;
        }
    }
}
