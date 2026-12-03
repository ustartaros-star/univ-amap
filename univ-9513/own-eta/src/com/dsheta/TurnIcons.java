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
