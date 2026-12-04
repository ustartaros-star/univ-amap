package com.dsheta;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;
import android.util.SparseArray;

/**
 * 高德官方转向图标加载器（绝不自己画）。
 *
 * 高德 APK 内置了按转向指令码编号的官方图标：res/drawable/sou&lt;code&gt;_night.png
 * （140x140 白色箭头，如 sou2=左转、sou3=右转、sou8=掉头、sou50+=环岛出口…）。
 * 我们的模块运行在高德进程内，直接按资源名向高德自己的资源表取图。
 */
final class TurnIcons {

    private static final String TAG = "DshEta";
    private static final SparseArray<Bitmap> CACHE = new SparseArray<>();
    private static final SparseArray<Object> MISS = new SparseArray<>();
    private static boolean logged = false;

    private TurnIcons() {
    }

    /**
     * 把高德协议里的原始转向图标码转成 sou<code> 资源码。
     * 对齐 GuideInfoProtocolData.convertIcon() 的映射（主屏用的就是转换后的码）：
     *   21/22/24 -> 11, 23 -> 12, 25/26/28 -> 17, 27 -> 18，其余不变。
     * 广播里的 NEXT_NEXT_TURN_ICON 是未转换的原始码，直接用会错图（例如环形箭头）。
     */
    private static Boolean switchNewIcon;

    /** 读高德 TurboConfig 开关 isNeedSwitchNewIconID（switchIcon 实际用的就是它）。 */
    private static boolean switchNewIconEnabled() {
        if (switchNewIcon != null) {
            return switchNewIcon;
        }
        boolean v = true;
        try {
            Class<?> c = Class.forName("zm");
            Object inst = c.getMethod("d").invoke(null);
            Object r = c.getMethod("a", String.class, boolean.class)
                    .invoke(inst, "isNeedSwitchNewIconID", Boolean.FALSE);
            v = Boolean.TRUE.equals(r);
        } catch (Throwable t) {
            Log.w(TAG, "switchNewIcon config unavailable: " + t);
        }
        switchNewIcon = v;
        return v;
    }
    static int convert(int code) {
        int c = code;
        switch (code) {
            case 21:
            case 22:
            case 24:
                c = 11;
                break;
            case 23:
                c = 12;
                break;
            case 25:
            case 26:
            case 28:
                c = 17;
                break;
            case 27:
                c = 18;
                break;
            default:
                break;
        }
        /* 新图标 ID（65/66 …）在高德主屏走的是新图标库；副屏只能加载旧库 sou<code>，
         * 按 switchIcon 的等价关系映射：65->4，66->5，保证与主屏形状一致。 */
        if (c == 65) {
            c = 4;
        } else if (c == 66) {
            c = 5;
        } else if (c == 67) {
            c = 6;
        } else if (c == 68) {
            c = 7;
        }
        return c;
    }
    /** 解析广播里的 addIcon / nextNextAddIcon 字符串：可能是 "sou21"、"sou21_night"、数字码，或逗号分隔。 */
    static Bitmap bitmapFromValue(Context ctx, String value) {
        if (ctx == null || value == null) {
            return null;
        }
        String v = value.trim();
        if (v.length() == 0) {
            return null;
        }
        String first = v.split("[,;|\\[\\]]")[0].trim();
        if (first.length() == 0) {
            return null;
        }
        try {
            int resId = ctx.getResources().getIdentifier(first, "drawable", ctx.getPackageName());
            if (resId != 0) {
                return BitmapFactory.decodeResource(ctx.getResources(), resId);
            }
        } catch (Throwable ignore) {
        }
        try {
            int code = Integer.parseInt(first);
            Bitmap b = bitmap(ctx, convert(code));
            if (b != null) {
                return b;
            }
        } catch (Throwable ignore) {
        }
        try {
            String cand = first.startsWith("sou") ? first : ("sou" + first);
            int resId = ctx.getResources().getIdentifier(cand, "drawable", ctx.getPackageName());
            if (resId != 0) {
                return BitmapFactory.decodeResource(ctx.getResources(), resId);
            }
        } catch (Throwable ignore) {
        }
        Log.w(TAG, "addIcon unresolved: '" + value + "'");
        return null;
    }

    static synchronized Bitmap bitmap(Context ctx, int code) {
        if (ctx == null || code < 0) {
            return null;
        }
        Bitmap cached = CACHE.get(code);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        if (MISS.get(code) != null) {
            return null;
        }
        try {
            String[] names = {"sou" + code + "_night", "sou" + code};
            int resId = 0;
            String used = null;
            for (String n : names) {
                resId = ctx.getResources().getIdentifier(n, "drawable", ctx.getPackageName());
                if (resId != 0) {
                    used = n;
                    break;
                }
            }
            if (resId == 0) {
                MISS.put(code, Boolean.TRUE);
                if (!logged) {
                    logged = true;
                    Log.w(TAG, "turn icon resource missing for code " + code);
                }
                return null;
            }
            Bitmap bm = BitmapFactory.decodeResource(ctx.getResources(), resId);
            if (bm != null) {
                CACHE.put(code, bm);
                Log.w(TAG, "official icon loaded: " + used + " -> "
                        + bm.getWidth() + "x" + bm.getHeight());
            }
            return bm;
        } catch (Throwable t) {
            Log.w(TAG, "icon load failed: " + t);
            return null;
        }
    }
}
