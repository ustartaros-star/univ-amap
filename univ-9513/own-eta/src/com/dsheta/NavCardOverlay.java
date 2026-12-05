package com.dsheta;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/**
 * 副屏「导航卡」悬浮层（主屏样式两行）。
 * 图标一律使用高德资源：
 *   第一行：优先使用 GuideBridge 取到的官方在线位图（复杂路口），否则用资源图标 sou&lt;code&gt;_night；
 *   第二行：资源图标 sou&lt;nextCode&gt;_night。
 * 位置/缩放来自 EtaConfig.navX / navY / navScale；可用区 1920x610 自动贴边。
 */
final class NavCardOverlay {

    private static final String TAG = "DshEta";

    private static WindowManager wm;
    private static NavCardView view;
    private static Display display;
    private static WindowManager.LayoutParams lp;
    private static Context appContext;

    private static int mainCode = -1;
    private static int mainRawCode = -1;
    private static int nextRawCode = -1;
    private static int nextCode = -1;
    private static Bitmap onlineBitmap;
    private static int onlineCode = -1;

    private static String distText = "";
    private static String roadText = "";
    private static String nextDistText = "";
    private static String mainAddText = "";
    private static String nextAddText = "";
    private static String nextRoadText = "";

    private NavCardOverlay() {
    }

    static void update(Context appCtx, String dist, String road, int icon,
                       String mainAdd, String nextDist, String nextRoad, int nextIcon,
                       String nextAdd) {
        try {
            if (OverlayControl.suppressed) {
                return;
            }
            Context ctx = appCtx == null ? appContext : appCtx;
            if (ctx == null) {
                return;
            }
            appContext = ctx;
            distText = dist == null ? "" : dist;
            roadText = road == null ? "" : road;
            nextDistText = nextDist == null ? "" : nextDist;
            nextRoadText = nextRoad == null ? "" : nextRoad;
            mainAddText = mainAdd == null ? "" : mainAdd;
            nextAddText = nextAdd == null ? "" : nextAdd;
            if (icon != mainCode) {
                mainRawCode = icon;
            mainCode = TurnIcons.convert(icon);
            }
            nextRawCode = nextIcon;
            nextCode = TurnIcons.convert(nextIcon);
            if (!ensureAttached(ctx)) {
                return;
            }
            render();
        } catch (Throwable t) {
            Log.w(TAG, "nav update failed", t);
        }
    }

    /** 新的一帧数据：刷新文字与图标。 */
    private static void render() {
        if (OverlayControl.suppressed) {
            return;
        }
        final NavCardView v = view;
        final Context ctx = appContext;
        if (v == null || ctx == null) {
            return;
        }
        Bitmap mainTmp = (onlineBitmap != null && onlineCode == mainCode)
                ? onlineBitmap : TurnIcons.bitmap(ctx, mainCode);
        if (mainTmp == null) {
            mainTmp = IconMap.bitmap(ctx, mainRawCode);
        }
        final Bitmap main = mainTmp;
        Bitmap nextTmp = IconMap.bitmap(ctx, nextRawCode);
        if (nextTmp == null && nextCode > 0) {
            nextTmp = TurnIcons.bitmap(ctx, nextCode);
        }
        final Bitmap next = (nextDistText.length() > 0) ? nextTmp : null;
        final Bitmap mainAddBmp = TurnIcons.bitmapFromValue(ctx, mainAddText);
        final Bitmap nextAddBmp = TurnIcons.bitmapFromValue(ctx, nextAddText);
        final String nextDist = next == null ? "" : nextDistText;
        final String nextRoad = next == null ? "" : nextRoadText;
        v.post(new Runnable() {
            @Override
            public void run() {
                NavCardView vv = view;
                if (vv == null) {
                    return;
                }
                vv.setData(distText, roadText, nextDist, nextRoad);
                vv.setMainIcon(main);
                vv.setMainAddIcon(mainAddBmp);
                vv.setNextIcon(next);
                vv.setNextAddIcon(nextAddBmp);
                vv.setVisibility(View.VISIBLE);
            }
        });
        v.postDelayed(new Runnable() {
            @Override
            public void run() {
                clampToDisplay();
            }
        }, 60L);
    }

    static void hide() {
        try {
            final NavCardView v = view;
            if (v != null && v.getVisibility() != View.GONE) {
                v.setVisibility(View.GONE);
            }
        } catch (Throwable ignore) {
        }
    }

    /** GuideBridge 从 GuideInfoProtocolData.getOnlineIcon() 解码出的官方位图。 */
    static void setIconBitmap(final Bitmap b) {
        if (b == null) {
            return;
        }
        onlineBitmap = b;
        onlineCode = mainCode;
        final NavCardView v = view;
        if (v == null) {
            return;
        }
        v.post(new Runnable() {
            @Override
            public void run() {
                NavCardView vv = view;
                if (vv != null && onlineCode == mainCode) {
                    vv.setMainIcon(b);
                }
            }
        });
    }

    /** 调参应用后：更新导航卡的位置与缩放。 */
    static void applyConfig() {
        if (!EtaConfig.navShow) {
            hide();
            return;
        }
        try {
            NavCardView v = view;
            WindowManager w = wm;
            WindowManager.LayoutParams p = lp;
            if (v == null || w == null || p == null) {
                return;
            }
            p.x = EtaConfig.navX;
            p.y = EtaConfig.navY;
            v.setScale(EtaConfig.navScale);
            v.setAlpha(EtaConfig.navAlpha / 255f);
            v.setColors(EtaConfig.navFgColor, EtaConfig.navBgColor);
            try {
                w.updateViewLayout(v, p);
            } catch (Throwable t) {
                Log.w(TAG, "nav updateViewLayout failed", t);
            }
            Log.w(TAG, "nav config applied x=" + EtaConfig.navX + " y=" + EtaConfig.navY
                    + " scale=" + EtaConfig.navScale);
            v.postDelayed(new Runnable() {
                @Override
                public void run() {
                    clampToDisplay();
                }
            }, 60L);
        } catch (Throwable t) {
            Log.w(TAG, "nav applyConfig failed", t);
        }
    }

    private static void clampToDisplay() {
        try {
            NavCardView v = view;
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
            int nx = clamp(EtaConfig.navX, 0, Math.max(0, dw - cw));
            int ny = clamp(EtaConfig.navY, 0, Math.max(0, usableH - ch));
            if (nx != p.x || ny != p.y) {
                p.x = nx;
                p.y = ny;
                try {
                    w.updateViewLayout(v, p);
                } catch (Throwable t) {
                    Log.w(TAG, "nav clamp updateViewLayout failed", t);
                }
                Log.w(TAG, "nav clamped cfg(" + EtaConfig.navX + "," + EtaConfig.navY
                        + ") size(" + cw + "x" + ch + ") -> (" + nx + "," + ny + ")");
            }
        } catch (Throwable t) {
            Log.w(TAG, "nav clamp failed", t);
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
            NavCardView v = new NavCardView(displayCtx);
            v.setScale(EtaConfig.navScale);
            v.setAlpha(EtaConfig.navAlpha / 255f);
            v.setColors(EtaConfig.navFgColor, EtaConfig.navBgColor);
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
            p.x = EtaConfig.navX;
            p.y = EtaConfig.navY;
            w.addView(v, p);
            view = v;
            wm = w;
            lp = p;
            display = d;
            Log.w(TAG, "nav card attached on display " + d.getDisplayId()
                    + " (" + d.getWidth() + "x" + d.getHeight()
                    + ") x=" + p.x + " y=" + p.y);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "nav attach failed", t);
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
            Log.w(TAG, "nav pickDisplay failed", t);
            return null;
        }
    }
}
