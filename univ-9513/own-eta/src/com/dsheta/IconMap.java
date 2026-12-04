package com.dsheta;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;
import android.util.SparseArray;

/**
 * 主屏导航卡图标映射（v284）：native 钩 GuideInfoCard::GetOfflineManeuverIcon 学习
 * (icon, roundabout) -> 资源 id，副屏导航卡直接复用同一资源，保证"灰色分岔"组合图标一致。
 */
public final class IconMap {

    private static final String TAG = "DshEta";
    private static final SparseArray<Integer> MAP = new SparseArray<>();
    private static final SparseArray<Bitmap> CACHE = new SparseArray<>();

    private IconMap() {
    }

    /** native 回调。resId 为 0 表示未取到。 */
    public static void onNativeIcon(int icon, int roundabout, int resId) {
        try {
            if (resId <= 0) {
                return;
            }
            boolean changed = false;
            Integer old = MAP.get(icon);
            if (old == null || old != resId) {
                MAP.put(icon, resId);
                changed = true;
            }
            DshLog.w("IconMap", "icon=" + icon + " round=" + roundabout
                    + " res=0x" + Integer.toHexString(resId));
            if (changed) {
                Log.w(TAG, "iconmap: icon=" + icon + " round=" + roundabout
                        + " res=0x" + Integer.toHexString(resId));
            }
        } catch (Throwable ignore) {
        }
    }

    /** 按原始图标码取主屏同款图标资源。 */
    static Bitmap bitmap(Context ctx, int icon) {
        if (ctx == null || icon <= 0) {
            return null;
        }
        Integer resId = MAP.get(icon);
        if (resId == null || resId <= 0) {
            return null;
        }
        Bitmap cached = CACHE.get(resId);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        try {
            Bitmap b = BitmapFactory.decodeResource(ctx.getResources(), resId);
            if (b != null) {
                CACHE.put(resId, b);
            }
            return b;
        } catch (Throwable t) {
            Log.w(TAG, "iconmap decode failed: " + t);
            return null;
        }
    }
}
