package com.dsheta;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * 閸擃垰鐫嗛妴宀冩簠闁挻瀵氬鏇熸蒋閵嗗秵鍋撳ù顔肩湴閵? *
 * 閻╁瓨甯寸€圭偘绶ラ崠鏍彯瀵拌渹瀵岀仦蹇曟暏閻ㄥ嫬甯悽鐔绘簠闁捇娼伴弶?View閿涘牊璐╁ǎ鍡欒 hh閿涘瞼鎴烽幍?nk/ge閿涘绱? * 閸ョ姵顒濈粻顓炪仈閵嗕焦甯归懡鎰簠闁捇鐝禍顔衡偓浣稿瀻閹佃鐗卞蹇庣瑢娑撹鐫嗙€瑰苯鍙忔稉鈧懛杈剧幢
 * 娴ｅ秶鐤?/ 缂傗晜鏂?/ 闁繑妲戞惔?/ 閼冲本娅欓懝鑼暠閺堫剚膩閸ф甯堕崚璁圭礄鐠嬪啫寮?App 閸欘垱鏁奸敍宀€鐝涢崡宕囨晸閺佸牆鑻熼幐浣风畽閸栨牭绱氶妴? *
 * 閺佺増宓侀弶銉︾爱閿涙ndroidWidgetNavi.onShowNaviLaneInfo / AndroidWidgetCruise.onShowCruiseLaneInfo
 * 閻?smali 閹稿倿鎸?-> LaneBridge -> 鏉╂瑩鍣烽妴? */
public final class LaneBarOverlay {

    private static final String TAG = "DshEta";

    /* ===== 主屏车道指引硬信号（native 钩子，见 ds_lane_main_hook.c） ===== */
    private static volatile int nativeNaviVis = -1;
    private static volatile int nativeCruiseVis = -1;
    /**
     * v289：导航中主屏 OnTrafficLaneVisibleChanged 会在 0/1 之间抖动（车道数据刷新），
     * 用"最近一次显示信号"做 900ms 防抖，避免副屏车道条跟着闪/短时消失。
     */
    private static volatile long lastShowSignalAt = 0L;
    private static final long HIDE_DELAY_MS = 900L;

    private static boolean showSignalRecent() {
        return SystemClock.elapsedRealtime() - lastShowSignalAt < HIDE_DELAY_MS;
    }

    /** native 回调（可能在渲染线程）：主屏车道指引可见性。 */
    static void onMainLaneVisible(boolean navi, boolean vis) {
        final int v = vis ? 1 : 0;
        if (navi) {
            if (nativeNaviVis == v) {
                return;
            }
            nativeNaviVis = v;
        } else {
            if (nativeCruiseVis == v) {
                return;
            }
            nativeCruiseVis = v;
        }
        Log.w(TAG, "lane native signal navi=" + navi + " vis=" + v);
        if (v == 1) {
            lastShowSignalAt = SystemClock.elapsedRealtime();
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                MAIN.removeCallbacks(HIDE_DEBOUNCE);
                if (v == 0) {
                    MAIN.postDelayed(HIDE_DEBOUNCE, HIDE_DELAY_MS);
                } else {
                    showBar();
                }
            }
        });
    }

    private static final Runnable HIDE_DEBOUNCE = new Runnable() {
        @Override
        public void run() {
            if (showSignalRecent()) {
                /* 刚又出现显示信号：继续等，不隐藏 */
                MAIN.postDelayed(this, HIDE_DELAY_MS);
                return;
            }
            hideView();
        }
    };

    /** native 回调：主屏 Show 事件（车道内容可能已更新）。 */
    static void onMainLaneShowEvent(final boolean navi) {
        lastShowSignalAt = SystemClock.elapsedRealtime();
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (nativeVis(navi) == 0 && !showSignalRecent()) {
                    return;
                }
                showBar();
            }
        });
    }

    private static int nativeVis(boolean navi) {
        return navi ? nativeNaviVis : nativeCruiseVis;
    }

    /** 主屏仍在显示车道指引时，把已构建好的车道条重新显示出来。 */
    private static void showBar() {
        try {
            if (OverlayControl.suppressed) {
                return;
            }
            NativeBridge.crumb("J.laneShow", 0);
            if (!EtaConfig.laneShow) {
                return;
            }
            if (lastFront == null || lastFront.length == 0) {
                Log.w(TAG, "lane native show but no content yet");
                return;
            }
            if (!ensureAttached()) {
                return;
            }
            /* v307：内容已缓存但自绘位图还没生成时（如内容回调早于可见信号），先从缓存重建再显示 */
            if (barView != null && barView.laneCount() == 0
                    && lastFront != null && lastFront.length > 0) {
                DshLog.w("Lane", "showBar rebuild from cache navi=" + lastNavi
                        + " front=" + java.util.Arrays.toString(lastFront));
                rebuildSprites(lastNavi);
            }
            /* v304：只有真的设置过车道内容才显示，避免显示未布局的空卡片 */
            if (barView != null && barView.laneCount() > 0) {
                barView.setVisibility(View.VISIBLE);
            }
            if (laneView != null) {
                laneView.setVisibility(View.GONE);
            }
            applyStyle();
        } catch (Throwable t) {
            Log.w(TAG, "lane showBar failed", t);
        }
    }

    /** 鏉烇箓浜鹃弫鐗堝祦閸嬫粍顒涢崥搴ｆ畱閸忔粌绨抽梾鎰閺冨爼妫块敍鍫ョ彯瀵板嘲褰ч崷銊ュ綁閸栨牗妞傞崶鐐剁殶閿涘奔绗夐懗钘夈亰閻叏绱氶妴?*/
    private static final int HIDE_MS = 30000;
    /** 100% 閺冨墎娴夌€?hh 閸樼喎顫愬〒鍙夌厠鐏忓搫顕惃鍕秺娑撯偓缁粯鏆熼敍灞煎▏閸擃垰鐫嗘潪锕備壕閺夆€茬瑢娑撹鐫嗙憴鍡氼潕鐏忓搫顕稉鈧懛娣偓?*/
    private static final float BASE_SCALE = 0.66f;
    /** v288：自绘车道卡的设计高度（与导航态一致，巡航单车道时也保持细长条而不是方块）。 */
    private static final int CARD_H = 115;
    /** 娴狀亣銆冮崣顖滄暏閸栧搫鐓欓敍姘俺闁?110px 鐞氼偉婧呴張娲偘閺夊潡浼勯幐鈽呯礄娑撳骸鍙剧€瑰啫宕遍悧鍥︾閼疯揪绱氶妴?*/
    private static final int USABLE_W = 1920;
    private static final int USABLE_H = 610;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile long lastUpdateAt = 0L;

    private static WindowManager wm;
    private static FrameLayout root;
    private static View laneView;
    private static LaneBarView barView;
    /* v288：巡航/导航统一自绘。hh 面板只作为箭头渲染源，不再直接显示到副屏。 */
    private static java.util.List<android.graphics.Bitmap> rawSprites;
    private static int panelW;
    private static int panelH = 115;
    private static View bgContainer;
    private static Display display;

    private static Method updateMethod;
    private static Method containerMethod;
    private static Method useInNaviMethod;
    private static boolean createFailed;
    private static boolean lastNeed;
    private static int[] lastBack, lastFront, lastExt;
    private static boolean[] lastRec;
    private static boolean lastNavi;
    private static String lastCoKey = "";

    private static boolean sameLane(int[] back, int[] front, int[] ext,
                                    boolean[] rec, boolean navi) {
        return navi == lastNavi
                && java.util.Arrays.equals(lastFront, front)
                && java.util.Arrays.equals(lastBack, back)
                && java.util.Arrays.equals(lastExt, ext)
                && java.util.Arrays.equals(lastRec, rec);
    }

    /* 鐠嬪啳鐦敍姘繁閸?isNavi 閸欏倹鏆熼敍?1=閻劌娲栫拫鍐ㄢ偓纭风礉0/1=瀵搫鍩楅敍澶涚礉閻劋绨В鏂款嚠鏉烇箓浜鹃弶锟犲帳閼?*/
    private static volatile int naviOverride = -1;

    static void setNaviOverride(int v) {
        naviOverride = v;
        lastNavi = !lastNavi;   /* 鐟欙箑褰傛稉鈧▎锟犲櫢缂?*/
        lastNeed = !lastNeed;
    }

    /* ===== v288：巡航/导航统一自绘（hh 面板只作渲染源） ===== */

    /** 卡片底色：laneBg==0 用默认蓝底。 */
    private static int laneBgColor() {
        return EtaConfig.laneBg != 0 ? EtaConfig.laneBg : 0xFF1E63D8;
    }

    /** 前景色（主箭头 / 分隔线）：默认白色。 */
    private static int laneFgColor() {
        int c = EtaConfig.laneFg;
        if ((c >>> 24) == 0) {
            return 0xFFFFFFFF;
        }
        return 0xFF000000 | (c & 0x00FFFFFF);
    }

    /** 非推荐车道的暗箭头：底色压暗 42%，保持主/次箭头的层次感。 */
    private static int laneDimColor(int bg) {
        int r = (int) (((bg >> 16) & 0xFF) * 0.58f);
        int g = (int) (((bg >> 8) & 0xFF) * 0.58f);
        int b = (int) ((bg & 0xFF) * 0.58f);
        int lum = (r * 30 + g * 59 + b * 11) / 100;
        if (lum < 40) {
            r = 88;
            g = 88;
            b = 88;   /* 纯黑/极暗底色时给暗箭头一点可见度 */
        }
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /**
     * 把 hh 面板里的箭头位图重新着色：亮箭头=前景色，暗箭头=底色压暗色。
     * 返回的位图可直接交给 LaneBarView 绘制（按内容外接矩形裁剪，保持比例）。
     */
    private static java.util.List<android.graphics.Bitmap> colorizeSprites(
            java.util.List<android.graphics.Bitmap> raw, int fg, int bg) {
        java.util.ArrayList<android.graphics.Bitmap> out = new java.util.ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        int maxH = 0;
        for (android.graphics.Bitmap b : raw) {
            if (b != null && !b.isRecycled() && b.getHeight() > maxH) {
                maxH = b.getHeight();
            }
        }
        if (maxH <= 0) {
            return out;
        }
        int dim = laneDimColor(bg);
        long t0 = SystemClock.elapsedRealtime();
        StringBuilder dbg = new StringBuilder();
        for (int i = 0; i < raw.size(); i++) {
            android.graphics.Bitmap src = raw.get(i);
            if (src == null || src.isRecycled()) {
                continue;
            }
            android.graphics.Bitmap work = src;
            int origH = src.getHeight();
            /* 车道数少时 hh 的单元格会变扁，统一拉到同一高度，避免箭头大小不一 */
            if (origH > 0 && origH < maxH * 0.92f) {
                int nw = Math.max(1, Math.round(src.getWidth() * (maxH / (float) origH)));
                work = android.graphics.Bitmap.createScaledBitmap(src, nw, maxH, true);
            }
            android.graphics.Bitmap colored = work.copy(
                    android.graphics.Bitmap.Config.ARGB_8888, true);
            if (colored == null) {
                continue;
            }
            colored.setDensity(work.getDensity());
            int w = colored.getWidth();
            int h = colored.getHeight();
            int[] px = new int[w * h];
            colored.getPixels(px, 0, w, 0, 0, w, h);
            boolean[] bright = new boolean[px.length];
            for (int k = 0; k < px.length; k++) {
                bright[k] = ((px[k] >>> 24) & 0xFF) >= 200;
            }
            int dimmed = 0;
            for (int k = 0; k < px.length; k++) {
                int p = px[k];
                int a = (p >>> 24) & 0xFF;
                if (a <= 8) {
                    px[k] = 0;
                    continue;
                }
                if (a >= 160) {
                    px[k] = 0xFF000000 | (fg & 0x00FFFFFF);
                    continue;
                }
                int x = k % w;
                int y = k / w;
                boolean nearBright = false;
                for (int dy = -1; dy <= 1 && !nearBright; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx;
                        int ny = y + dy;
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h) {
                            continue;
                        }
                        if (bright[ny * w + nx]) {
                            nearBright = true;
                            break;
                        }
                    }
                }
                if (nearBright) {
                    /* 前景色箭头的抗锯齿边：保留半透明前景色，不要填成暗色（否则箭头一圈黑边） */
                    int alpha = Math.min(255, a * 3);
                    px[k] = (alpha << 24) | (fg & 0x00FFFFFF);
                } else {
                    px[k] = dim;
                    dimmed++;
                }
            }
            colored.setPixels(px, 0, w, 0, 0, w, h);
            out.add(colored);
            dbg.append(i).append('/').append(w).append('x').append(h)
                    .append(" d").append(dimmed).append(' ');
        }
        long cost = SystemClock.elapsedRealtime() - t0;
        String key = out.size() + "/" + maxH + "/" + Integer.toHexString(fg) + "/"
                + Integer.toHexString(bg) + "/" + dbg;
        if (!key.equals(lastRecolorLog) || cost > 40) {
            lastRecolorLog = key;
            Log.w(TAG, "lane recolor " + cost + "ms fg=" + Integer.toHexString(fg)
                    + " bg=" + Integer.toHexString(bg) + " maxH=" + maxH + " " + dbg);
        }
        return out;
    }

    /** 调试：打印 hh 面板 View 树（看"未划线"等车道到底是什么控件）。 */
    static void dumpLaneTree() {
        try {
            StringBuilder sb = new StringBuilder();
            dumpTree(root, 0, sb);
            Log.w(TAG, "lane tree: " + sb);
        } catch (Throwable t) {
            Log.w(TAG, "lane tree failed", t);
        }
    }

    private static void dumpTree(View v, int depth, StringBuilder sb) {
        if (v == null || depth > 6) {
            return;
        }
        for (int i = 0; i < depth; i++) {
            sb.append(' ');
        }
        sb.append(v.getClass().getSimpleName()).append('[')
                .append(v.getWidth()).append('x').append(v.getHeight());
        if (v.getVisibility() != View.VISIBLE) {
            sb.append(" G").append(v.getVisibility());
        }
        sb.append(']');
        if (v instanceof android.widget.TextView) {
            sb.append('"').append(((android.widget.TextView) v).getText()).append('"');
        }
        sb.append('\n');
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount() && i < 24; i++) {
                dumpTree(g.getChildAt(i), depth + 1, sb);
            }
        }
    }

    /** 用缓存的原始箭头位图重新着色并显示自绘车道条（配置变化时也走这里即时生效）。 */
    private static void renderBar(boolean showIfHidden) {
        try {
            LaneBarView bar = barView;
            if (bar == null || rawSprites == null || rawSprites.isEmpty()) {
                return;
            }
            int bg = laneBgColor();
            int fg = laneFgColor();
            java.util.List<android.graphics.Bitmap> sprites =
                    colorizeSprites(rawSprites, fg, bg);
            if (sprites.isEmpty()) {
                return;
            }
            bar.setBgColor(bg);
            bar.setFgColor(fg);
            bar.setLanes(sprites, panelW, panelH);
            if (showIfHidden) {
                bar.setVisibility(View.VISIBLE);
            }
            if (laneView != null) {
                laneView.setVisibility(View.GONE);
            }
            applyStyle();
        } catch (Throwable t) {
            Log.w(TAG, "lane renderBar failed", t);
        }
    }

    /** 从 hh 面板收集最新箭头位图，再按自绘卡样式显示。 */
    private static void rebuildSprites(boolean navi) {
        laneView.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        panelW = laneView.getMeasuredWidth();
        /* v289：强制布局一次，否则"未划线"等文字车道没有尺寸，收集不到 */
        int mh = laneView.getMeasuredHeight();
        if (panelW > 0 && mh > 0) {
            laneView.layout(0, 0, panelW, mh);
        }
        /* 巡航只有一条车道时 hh 面板会变成大方块，卡片高度固定用设计基准，保证和导航一致 */
        panelH = CARD_H;
        java.util.List<android.graphics.Bitmap> raw = collectLaneSprites();
        if (raw.isEmpty()) {
            Log.w(TAG, "lane sprites empty navi=" + navi);
            hideView();
            return;
        }
        rawSprites = raw;
        renderBar(true);
        DshLog.w("Lane", "rebuild navi=" + navi + " n=" + raw.size()
                + " panel=" + panelW + "x" + mh);
        Log.w(TAG, "lane rebuild navi=" + navi + " n=" + raw.size()
                + " panel=" + panelW + "x" + mh + " " + lastChildKey);
    }

    private static volatile String lastSizeLog = "";
    private static String lastRecolorLog = "";
    private static String lastChildKey = "";

    /** 閸?hh 閻㈢喐鍨氶獮璺哄嚒娑撳﹨澹婇惃鍕槨閺嶈偐顔勬径缈犵秴閸ユ拝绱濇禍銈囩舶閼奉亞绮?LaneBarView 缂佺喍绔撮幒鎺斿閵?*/
    private static java.util.List<android.graphics.Bitmap> collectLaneSprites() {
        java.util.List<android.graphics.Bitmap> list = new java.util.ArrayList<>();
        StringBuilder sk = new StringBuilder();
        try {
            if (!(bgContainer instanceof android.view.ViewGroup)) {
                return list;
            }
            android.view.ViewGroup g = (android.view.ViewGroup) bgContainer;
            for (int i = 0; i < g.getChildCount(); i++) {
                android.view.View ch = g.getChildAt(i);
                if (ch == null || ch.getVisibility() != View.VISIBLE) {
                    continue;
                }
                int cw = ch.getWidth();
                int chh = ch.getHeight();
                sk.append(ch.getClass().getSimpleName()).append(':')
                        .append(cw).append('x').append(chh).append(' ');
                if (ch instanceof android.widget.ImageView) {
                    android.graphics.drawable.Drawable d =
                            ((android.widget.ImageView) ch).getDrawable();
                    if (!(d instanceof android.graphics.drawable.BitmapDrawable)) {
                        continue;
                    }
                    android.graphics.Bitmap b =
                            ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
                    if (b != null && !b.isRecycled()) {
                        android.graphics.Bitmap cp = null;
                        try {
                            cp = b.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
                        } catch (Throwable ignore) {
                        }
                        if (cp != null) {
                            list.add(cp);
                        }
                    }
                    continue;
                }
                /* v290：非图片车道（如"未划线"文字单元格）直接渲染成位图，保证车道数与主屏一致 */
                if (cw <= 0 || chh <= 0) {
                    continue;
                }
                android.graphics.Bitmap bm = null;
                try {
                    bm = android.graphics.Bitmap.createBitmap(
                            cw, chh, android.graphics.Bitmap.Config.ARGB_8888);
                    android.graphics.Canvas cv = new android.graphics.Canvas(bm);
                    ch.draw(cv);
                } catch (Throwable ignore) {
                    bm = null;
                }
                if (bm != null) {
                    list.add(bm);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "lane collect sprites failed", t);
        }
        String key = sk.toString();
        if (!key.equals(lastChildKey)) {
            lastChildKey = key;
            Log.w(TAG, "lane children: " + key);
        }
        return list;
    }

    private static int averageOpaqueColor(android.graphics.Bitmap bmp) {
        try {
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            if (w <= 0 || h <= 0) {
                return 0xFFFFFFFF;
            }
            int stepX = Math.max(1, w / 24);
            int stepY = Math.max(1, h / 24);
            long r = 0, g = 0, b = 0;
            int n = 0;
            for (int y = 0; y < h; y += stepY) {
                for (int x = 0; x < w; x += stepX) {
                    int p = bmp.getPixel(x, y);
                    int a = (p >>> 24) & 0xFF;
                    if (a < 64) {
                        continue;
                    }
                    r += (p >> 16) & 0xFF;
                    g += (p >> 8) & 0xFF;
                    b += p & 0xFF;
                    n++;
                }
            }
            if (n == 0) {
                return 0x00FFFFFF;
            }
            return (int) (((r / n) << 16) | ((g / n) << 8) | (b / n));
        } catch (Throwable t) {
            return 0xFFFFFFFF;
        }
    }

    /** 娴ｅ秴娴橀棃鐐衡偓蹇旀閸嶅繒绀岄惃鍕挬閸у洣绗夐柅蹇旀鎼达讣绱?~255閿涘绱濋悽銊ょ艾閸栧搫鍨庨垾婊勫腹閼?鐎圭偛绺鹃惂?閳ユ繀绗岄垾婊€绗夊楦款唴(閸楀﹪鈧繑妲戦惂?閳ユ縿鈧?*/
    private static int averageAlpha(android.graphics.Bitmap bmp) {
        try {
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            if (w <= 0 || h <= 0) {
                return 255;
            }
            int stepX = Math.max(1, w / 24);
            int stepY = Math.max(1, h / 24);
            long sum = 0;
            int n = 0;
            for (int y = 0; y < h; y += stepY) {
                for (int x = 0; x < w; x += stepX) {
                    int p = bmp.getPixel(x, y);
                    int a = (p >>> 24) & 0xFF;
                    if (a < 8) {
                        continue;
                    }
                    sum += a;
                    n++;
                }
            }
            return n == 0 ? 0 : (int) (sum / n);
        } catch (Throwable t) {
            return 255;
        }
    }
    /** 鐠囪瀵岀仦蹇氭簠闁挻娼担璺ㄦ暏閻ㄥ嫰娼ら幀浣规殶缂佸嫸绱癱o.g(back) / co.h(front) / co.i(ext) / co.j(recommend)閵?*/
    private static Object[] readCoArrays() {
        try {
            Class<?> c = Class.forName("co");
            int[] g = (int[]) c.getField("g").get(null);
            int[] h = (int[]) c.getField("h").get(null);
            int[] i = (int[]) c.getField("i").get(null);
            boolean[] j = (boolean[]) c.getField("j").get(null);
            if (h != null && h.length > 0) {
                return new Object[]{g, h, i, j};
            }
        } catch (Throwable ignore) {
        }
        return null;
    }

    private static final Runnable HIDE_TASK = new Runnable() {
        @Override
        public void run() {
            hideView();
        }
    };

    private static final Runnable SIZE_LOG = new Runnable() {
        @Override
        public void run() {
            try {
                View tv = barView != null ? barView : laneView;
                if (tv != null) {
                    int[] pos = clampPosition(BASE_SCALE * EtaConfig.laneScale);
                    tv.setX(pos[0]);
                    tv.setY(pos[1]);
                    /* v272：只在尺寸/可见性/位置变化时打印，避免每秒轮询刷日志 */
                    String sk = tv.getWidth() + "x" + tv.getHeight() + "|" + tv.getVisibility()
                            + "|" + (int) tv.getX() + "|" + (int) tv.getY()
                            + "|" + tv.getScaleX();
                    if (!sk.equals(lastSizeLog)) {
                        lastSizeLog = sk;
                        Log.w(TAG, "lane size=" + tv.getWidth() + "x" + tv.getHeight()
                                + " vis=" + tv.getVisibility()
                                + " x=" + tv.getX() + " y=" + tv.getY()
                                + " scale=" + tv.getScaleX() + " selfdrawn=1");
                    }
                }
            } catch (Throwable ignore) {
            }
        }
    };

    private LaneBarOverlay() {
    }

    /** 閺€璺哄煂閳ユ粎婀″锝夋閽樺繆鈧繀淇婇崣鍑ょ礄hide scene=0閿涘鎮楀鎯扮箿 2.5s 闂呮劘妫岄敍娑欐埂闂傜瀚㈤張澶嬫煀閻ㄥ嫯婧呴柆鎾存殶閹诡喖鍨崣鏍ㄧХ閵?*/
    static void onHideSignal() {
        MAIN.removeCallbacks(HIDE_SOON);
        MAIN.postDelayed(HIDE_SOON, 2500L);
    }

    /** 巡航隐藏回调：延迟 3s 再隐藏，期间有新的车道数据就取消（防抖动/防残留）。 */
    static void onCruiseHideSignal() {
        MAIN.removeCallbacks(HIDE_SOON);
        MAIN.postDelayed(HIDE_SOON, 3000L);
    }

    private static final Runnable HIDE_SOON = new Runnable() {
        @Override
        public void run() {
            if (nativeVis(lastNavi) == 1 || showSignalRecent()) {
                Log.w(TAG, "lane hide skipped (native visible)");
                return;
            }
            hideView();
        }
    };

    /** 鏉烇箓浜鹃弫鐗堝祦閺囧瓨鏌婇敍鍫滃瘜缁捐法鈻奸敍澶堚偓?*/
    static void update(int[] back, int[] front, int[] ext, boolean[] rec, boolean navi) {
        try {
            if (OverlayControl.suppressed) {
                return;
            }
            NativeBridge.crumb("J.laneUpd", front == null ? 0 : front.length);
            MAIN.removeCallbacks(HIDE_SOON);
            int hard = nativeVis(navi);
            /* v307：即使主屏当前隐藏，也要把最新车道内容处理并缓存（只控制是否显示）。
             * 否则"内容回调早于可见信号"时新内容被丢弃，之后 showBar 只能显示旧图
             * （表现为巡航换了几条路，仪表车道还停在旧内容）。 */
            boolean nativeHidden = (hard == 0 && !showSignalRecent());
            if (!EtaConfig.laneShow) {
                hideView();
                return;
            }
            /* 娑撹鐫嗘潪锕備壕閺夛紕鏁ら惃鍕Ц co.g/h/i/j閿涘牏鏁?ob.l(LaneInfo) 閸愭瑥鍙嗛敍澶涚礉閸忔湹鑵?j 閺勵垪鈧粍甯归懡鎰簠闁挴鈧繃鏆熺紒鍕剁幢
               閹存垳婊戦崥鍕礀鐠嬪啯瀣侀崚鎵畱 LaneInfo 閸嬭泛褰?recommend=null閿涘奔绱扮€佃壈鍤ч崗銊╁劥閻㈢粯鍨氶幒銊ㄥ礃閼硅绱欓惂鍊熷閿涘鈧?               娴兼ê鍘涚拠?co 閻ㄥ嫰娼ら幀浣规殶缂佸嫸绱濇穱婵婄槈娑撳簼瀵岀仦蹇庣閼锋番鈧?*/
            /* v306：co.g/h/i/j 是高德主屏导航车道数据；巡航态可能停留在最后一次导航值。
             * 仅导航态用它校正，巡航态必须用 AndroidWidgetCruise 回调里的 LaneInfo 数组，
             * 否则仪表车道会一直显示导航最后一段（用户反馈：巡航换了几条路仍显示 左/直/直）。 */
            Object[] co = navi ? readCoArrays() : null;
            if (co != null) {
                if (co[0] != null) {
                    back = (int[]) co[0];
                }
                if (co[1] != null) {
                    front = (int[]) co[1];
                }
                if (co[2] != null) {
                    ext = (int[]) co[2];
                }
                if (co[3] != null) {
                    rec = (boolean[]) co[3];
                }
                String ck = java.util.Arrays.toString(front) + "/"
                        + java.util.Arrays.toString(rec);
                if (!ck.equals(lastCoKey)) {
                    lastCoKey = ck;
                    Log.w(TAG, "lane co used front=" + java.util.Arrays.toString(front)
                            + " rec=" + java.util.Arrays.toString(rec));
                }
            }
            if (front == null || front.length == 0) {
                Log.w(TAG, "lane hide: front empty navi=" + navi);
                hideOrDefer(navi);
                return;
            }
            lastUpdateAt = System.currentTimeMillis();
            if (!ensureAttached()) {
                return;
            }
            if (laneView == null || updateMethod == null) {
                return;
            }
            /* 鏉烇箓浜鹃弫鐗堝祦濞屸€冲綁閸栨牗妞傞崣顏冪箽閹镐礁褰茬憴渚婄礉娑撳秹鍣告径宥堢殶閻?t()閿涘澅() 娴兼岸鍣稿鍝勭摍 View閿涘矂鐝０鎴ｇ殶閻劋绱伴幏鏍ㄥ弮鏉烇附婧€閿?*/
            if (barView != null && barView.getVisibility() == View.VISIBLE
                    && sameLane(back, front, ext, rec, navi)) {
                return;
            }
            lastBack = back == null ? null : back.clone();
            lastFront = front == null ? null : front.clone();
            lastExt = ext == null ? null : ext.clone();
            lastRec = rec == null ? null : rec.clone();
            lastNavi = navi;
            int n = front.length;
            int[] back2 = padInt(back, n);
            int[] ext2 = padInt(ext, n);
            boolean[] rec2 = padBool(rec, n);
            if (useInNaviMethod != null) {
                useInNaviMethod.invoke(laneView, navi);
            }
            Object ret = updateMethod.invoke(laneView,
                    back2, front, ext2, rec2, 360, 360,
                    naviOverride >= 0 ? naviOverride == 1 : navi);
            boolean need = ret instanceof Boolean && (Boolean) ret;
            if (need != lastNeed) {
                lastNeed = need;
                Log.w(TAG, "lane panel need=" + need + " front=" + java.util.Arrays.toString(front)
                        + " rec=" + (rec2 == null ? "null" : java.util.Arrays.toString(rec2))
                        + " size=" + laneView.getWidth() + "x" + laneView.getHeight());
            }
            if (need) {
                /* v288：导航/巡航统一用自绘车道条（巡航不再复制主屏 hh 面板） */
                rebuildSprites(navi);
            }
            if (!need) {
                Log.w(TAG, "lane hide: need=false front=" + java.util.Arrays.toString(front)
                        + " navi=" + navi);
                hideOrDefer(navi);
                return;
            }
            applyStyle();
            startMainWatch();
            if (barView != null) {
                barView.requestLayout();
            }
            if (root != null) {
                root.requestLayout();
            }
            if (nativeHidden) {
                /* 内容已更新但主屏当前不显示：先隐藏，等可见信号来了 showBar 直接用最新图 */
                hideView();
            }
            MAIN.removeCallbacks(SIZE_LOG);
            MAIN.postDelayed(SIZE_LOG, 800L);
            /* 娑撳秴浠涚€规碍妞傞梾鎰閿涙艾褰х憰浣峰瘜鐏炲繗绻曢張澶庢簠闁挻瀵氬鏇礄閺佺増宓侀崷銊︽纯閺傚府绱氶敍灞藉鐏炲繐姘ㄦ稉鈧惄瀛樻▔缁€鐚寸幢
               闂呮劘妫岄崣顏嗘暠 缁岄缚婧呴柆鎾存殶閹?/ 闁偓閸戝搫顕遍懜?/ 閻劍鍩涢崗鎶芥４瀵偓閸?鐟欙箑褰傞妴?*/
        } catch (Throwable t) {
            Log.w(TAG, "lane update failed", t);
        }
    }

    /** 鐎佃壈鍩呯紒鎾存将 / 闂呮劘妫岄崶鐐剁殶閵?*/
    static void clear() {
        Log.w(TAG, "lane clear");
        MAIN.removeCallbacks(HIDE_TASK);
        if (nativeVis(lastNavi) == 1 || showSignalRecent()) {
            /* 硬信号仍显示：内容回调里的“清空”只是瞬时抖动，不要跟着消失 */
            Log.w(TAG, "lane clear skipped (native visible)");
            return;
        }
        hideView();
    }

    /**
     * 妤傛ê鐥夐崢鐔烘晸 onHide 閸ョ偠鐨熼敍姘剁彯瀵板嘲婀€佃壈鍩呮稉顓濈窗閸涖劍婀￠幀?show/hide閿?     * 娑撳秷鍏橀崷?hide 閺冨墎鐝涢崡鎶芥閽樺骏绱欓崥锕€鍨潪锕備壕閺夆€冲涧闂傤亙绔存稉銈囶潡閿涘鈧?     * 閸欘亝婀佺捄婵囨付閸氬簼绔村▎鈩冩殶閹诡喛绉存潻?1.2s 閹靛秶婀″锝夋閽樺繈鈧?     */
    static void hideIfStale() {
        MAIN.removeCallbacks(STALE_TASK);
        MAIN.postDelayed(STALE_TASK, 2500L);
    }

    private static final Runnable STALE_TASK = new Runnable() {
        @Override
        public void run() {
            if (System.currentTimeMillis() - lastUpdateAt > 2500L) {
                Log.w(TAG, "lane hide: stale (>2.5s no data)");
                hideView();
            }
        }
    };

    /** 鐠嬪啫寮惔鏃傛暏閸氬函绱版担宥囩枂/缂傗晜鏂?闁繑妲戞惔?閼冲本娅欓懝?瀵偓閸忓磭鐝涢崡宕囨晸閺佸牄鈧?*/
    static void applyConfig() {
        try {
            if (!EtaConfig.laneShow) {
                hideView();
                return;
            }
            if (laneView == null) {
                return;
            }
            renderBar(false);
            applyStyle();
        } catch (Throwable t) {
            Log.w(TAG, "lane applyConfig failed", t);
        }
    }


    /** 巡航（navi=false）里高德会周期性给空/need=false，不能立刻隐藏；延迟 8s 再看。 */
    private static void hideOrDefer(boolean navi) {
        int hard = nativeVis(navi);
        if (hard == 1) {
            Log.w(TAG, "lane keep visible (native) navi=" + navi);
            return;
        }
        if (hard == 0) {
            if (!showSignalRecent()) {
                hideView();
            }
            return;
        }
        if (!navi) {
            MAIN.removeCallbacks(HIDE_SOON);
            MAIN.postDelayed(HIDE_SOON, 8000L);
            return;
        }
        hideView();
    }

    /** 每 500ms 检查主屏车道条是否还可见；主屏隐藏就跟着隐藏（硬信号）。 */
    private static final Runnable MAIN_WATCH = new Runnable() {
        @Override
        public void run() {
            /* 只用主屏可见性判断巡航；导航态的 hh 实例不一定是主屏显示的那个，不能用它隐藏 */
            int h = nativeVis(lastNavi);
            if (h >= 0) {
                if (h == 1) {
                    lastShowSignalAt = SystemClock.elapsedRealtime();
                    showBar();
                } else if (!showSignalRecent()) {
                    /* v289：主屏信号在 0/1 间抖动，只有持续隐藏超过阈值才真正隐藏 */
                    hideView();
                }
                MAIN.postDelayed(this, 500L);
                return;
            }
            if (!lastNavi && !MainLaneRef.visible() && !showSignalRecent()) {
                hideView();
                return;
            }
            MAIN.postDelayed(this, 500L);
        }
    };

    private static void startMainWatch() {
        MAIN.removeCallbacks(MAIN_WATCH);
        MAIN.postDelayed(MAIN_WATCH, 500L);
    }

    private static void hideView() {
        try {
            NativeBridge.crumb("J.laneHide", 0);
            if (barView != null && barView.getVisibility() != View.GONE) {
                barView.setVisibility(View.GONE);
            }
            if (laneView != null && laneView.getVisibility() != View.GONE) {
                laneView.setVisibility(View.GONE);
            }
        } catch (Throwable ignore) {
        }
    }

    private static void applyStyle() {
        View target = barView != null ? barView : laneView;
        if (target == null) {
            return;
        }
        try {
            float k = BASE_SCALE * EtaConfig.laneScale;
            int[] pos = clampPosition(k);
            target.setX(pos[0]);
            target.setY(pos[1]);
            target.setPivotX(0f);
            target.setPivotY(0f);
            target.setScaleX(k);
            target.setScaleY(k);
            target.setAlpha(EtaConfig.laneAlpha / 255f);
            if (barView != null) {
                barView.setBgColor(EtaConfig.laneBg != 0 ? EtaConfig.laneBg : 0xFF1E63D8);
            }
        } catch (Throwable t) {
            Log.w(TAG, "lane applyStyle failed", t);
        }
    }

    /**
     * 閹跺﹨婧呴柆鎾存蒋闁藉啿鍩楅崷?1920鑴?10 閸欘垳鏁ら崠鍝勭厵閸愬拑绱欓崣顏勫閸濆秵妯夌粈杞扮秴缂冾噯绱濇稉宥呮礀閸愭瑩鍘ょ純顕嗙礆閿?     * 閻劍鍩涢幎?X/Y 鐠佹儳鍩岀仦蹇撶婢舵牗妞傞敍宀冨殰閸斻劏鍒涙潏鐧哥礉娣囨繆鐦夋慨瀣矒閸欘垵顫嗛妴?     */
    private static int[] clampPosition(float scale) {
        View target = barView != null ? barView : laneView;
        int w = target != null ? target.getWidth() : 0;
        int h = target != null ? target.getHeight() : 0;
        int maxX = Math.max(0, USABLE_W - Math.round(w * scale));
        int maxY = Math.max(0, USABLE_H - Math.round(h * scale));
        int nx = EtaConfig.laneX < 0 ? 0 : (EtaConfig.laneX > maxX ? maxX : EtaConfig.laneX);
        int ny = EtaConfig.laneY < 0 ? 0 : (EtaConfig.laneY > maxY ? maxY : EtaConfig.laneY);
        if (nx != EtaConfig.laneX || ny != EtaConfig.laneY) {
            if (lastClampedX != nx || lastClampedY != ny) {
                lastClampedX = nx;
                lastClampedY = ny;
                Log.w(TAG, "lane clamped: cfg(" + EtaConfig.laneX + "," + EtaConfig.laneY
                        + ") size(" + w + "x" + h + "*" + scale + ") -> (" + nx + "," + ny
                        + ") max(" + maxX + "," + maxY + ")");
            }
        }
        return new int[]{nx, ny};
    }

    private static int lastClampedX = -1;
    private static int lastClampedY = -1;


    private static int[] padInt(int[] src, int n) {
        if (src != null && src.length >= n) {
            return src;
        }
        int[] out = new int[n];
        if (src != null) {
            System.arraycopy(src, 0, out, 0, src.length);
        }
        return out;
    }

    private static boolean[] padBool(boolean[] src, int n) {
        if (src != null && src.length >= n) {
            return src;
        }
        boolean[] out = new boolean[n];
        if (src != null) {
            System.arraycopy(src, 0, out, 0, src.length);
        }
        return out;
    }

    private static int dp(int v) {
        /* v263：基准参考缩放（1920x720@280dpi），不跟随系统 dpi */
        return RefScale.pxInt(v);
    }

    /**
     * 鐎靛棗瀹崇悰銉ヤ缉閿涙h 鐟欏棗娴橀弰顖滄暏閸擃垰鐫?display context 閸掓稑缂撻惃鍕剁礄閺堫剛骞嗘晶?280dpi閿涘绱?     * 閼板奔瀵岀仦蹇氭簠闁挻娼弰?190dpi 娑撳瑕嗛弻鎾舵畱閿涘瞼娲块幒?100% 娴兼艾銇?1.47 閸婂秲鈧?     * 鏉╂瑩鍣烽幐?鎼存梻鏁ょ€靛棗瀹?/ 閸擃垰鐫嗙€靛棗瀹?瑜版帊绔撮敍灞煎▏ 100% 閺冩湹绗屾稉璇茬潌鐟欏棜顫庢径褍鐨稉鈧懛娣偓?     */
    /* v303：一键隐藏（不绘制）：移除车道悬浮窗并释放视图。 */
    static void setSuppressed(boolean on) {
        if (on) {
            detach();
        }
    }

    private static void detach() {
        try {
            final FrameLayout r = root;
            final WindowManager w = wm;
            if (r != null && w != null) {
                w.removeViewImmediate(r);
            }
        } catch (Throwable ignore) {
        }
        root = null;
        laneView = null;
        barView = null;
        bgContainer = null;
        wm = null;
        display = null;
        createFailed = false;
        /* v304：清理车道条缓存/状态，避免恢复绘制时用旧数据把未初始化的视图显示出来 */
        rawSprites = null;
        lastBack = null;
        lastFront = null;
        lastExt = null;
        lastChildKey = "";
        panelW = 0;
        panelH = CARD_H;
        lastClampedX = -1;
        lastClampedY = -1;
    }

    private static float baseScale() {
        /* v263：以 1920x720@280dpi 为基准，把 display context 按自身 density 渲染的视图缩放回基准观感 */
        try {
            return RefScale.scaleForContext(laneView.getContext());
        } catch (Throwable ignore) {
        }
        return 1f;
    }

    private static boolean ensureAttached() {
        if (OverlayControl.suppressed) {
            return false;
        }
        if (laneView != null && root != null && wm != null) {
            return true;
        }
        if (createFailed) {
            return false;
        }
        try {
            Context appCtx = GuideBridge.appCtx;
            if (appCtx == null) {
                return false;
            }
            Display d = pickDisplay(appCtx);
            if (d == null) {
                Log.w(TAG, "lane: no external display");
                return false;
            }
            Context displayCtx = appCtx.createDisplayContext(d);
            WindowManager w = (WindowManager) displayCtx.getSystemService(Context.WINDOW_SERVICE);
            if (w == null) {
                return false;
            }
            FrameLayout r = new FrameLayout(displayCtx);
            r.setClipChildren(false);
            r.setClipToPadding(false);

            Class<?> cls = Class.forName("hh");
            Constructor<?> ctor = cls.getConstructor(Context.class, int.class, int.class);
            /* 82/115 閺?720 妤傛顔曠拋鈥虫綏閺嶅洣绗呴惃鍕斧婵鍎氱槐鐙呯幢
               鐎圭偞绁撮崜顖氱潌 280dpi 娑撳瑕嗛弻鎾冲毉閺夈儲鐦稉璇茬潌鏉烇箓浜鹃弶鈥炽亣 ~1.37 閸婂稄绱?               閸?applyStyle 闁插瞼鏁?BASE_SCALE 瑜版帊绔撮敍灞煎▏ 100% 娑撳簼瀵岀仦蹇氼潒鐟欏鏄傜€甸晲绔撮懛娣偓?*/
            View v = (View) ctor.newInstance(displayCtx, 82, 115);
            v.setVisibility(View.GONE);
            v.setPivotX(0f);
            v.setPivotY(0f);
            updateMethod = cls.getMethod("t", int[].class, int[].class, int[].class,
                    boolean[].class, int.class, int.class, boolean.class);
            containerMethod = cls.getMethod("getDriveWayContainer");
            try {
                useInNaviMethod = cls.getMethod("setUseInNaviState", boolean.class);
            } catch (Throwable ignore) {
                useInNaviMethod = null;
            }
            Object container = containerMethod.invoke(v);
            if (container instanceof View) {
                bgContainer = (View) container;
            }
            r.addView(v, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT));
            LaneBarView bar = new LaneBarView(displayCtx);
            bar.setVisibility(View.GONE);
            r.addView(bar, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT));
            barView = bar;

            WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    Build.VERSION.SDK_INT >= 26
                            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            p.gravity = Gravity.TOP | Gravity.START;
            w.addView(r, p);

            root = r;
            laneView = v;
            wm = w;
            display = d;
            applyStyle();
            Log.w(TAG, "lane overlay attached on display " + d.getDisplayId()
                    + " (" + d.getWidth() + "x" + d.getHeight() + ")");
            return true;
        } catch (Throwable t) {
            createFailed = true;
            Log.w(TAG, "lane overlay attach failed", t);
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
            Log.w(TAG, "lane pickDisplay failed", t);
            return null;
        }
    }
}
