package com.dsheta;

import android.content.Context;

/**
 * 统一"基准参考缩放"（v263）。
 *
 * 背景：部分覆盖层之前用 `getResources().getDisplayMetrics().density` 换算像素，
 * 车机/模拟器把 dpi 改成非 280 时组件会跟着变大变小，与设计不符。
 *
 * 约定：所有自绘组件的尺寸以 **1920×720 @ 280dpi** 为基准（density = 280/160 = 1.75），
 * 之后不再跟随系统/显示 dpi 变化；需要适配实际显示时按显示分辨率比例另算（暂只固定 720p）。
 */
public final class RefScale {

    /** 基准 density：1920×720 @ 280dpi */
    public static final float BASE_DENSITY = 1.75f;
    /** 基准分辨率 */
    public static final int BASE_W = 1920;
    public static final int BASE_H = 720;

    private RefScale() {
    }

    /** 基准 dp → px（与系统 density 无关）。 */
    public static float px(float dp) {
        return dp * BASE_DENSITY;
    }

    public static int pxInt(float dp) {
        return Math.round(dp * BASE_DENSITY);
    }

    /** 某个已按自身 density 渲染的 View，需要缩放多少才能回到基准观感。 */
    public static float scaleForContext(Context ctx) {
        try {
            float d = ctx.getResources().getDisplayMetrics().density;
            if (d > 0.01f) {
                return BASE_DENSITY / d;
            }
        } catch (Throwable ignore) {
        }
        return 1f;
    }

    /** 按实际屏幕分辨率相对 720p 基准的额外系数（可选）。 */
    public static float resScale(Context ctx) {
        try {
            int h = ctx.getResources().getDisplayMetrics().heightPixels;
            if (h > 0) {
                return h / (float) BASE_H;
            }
        } catch (Throwable ignore) {
        }
        return 1f;
    }
}
