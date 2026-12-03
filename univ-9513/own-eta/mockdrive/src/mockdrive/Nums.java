package com.mockdrive;

import android.content.Intent;

/**
 * Intent 数值 extra 的容错读取。
 *
 * 坑：`adb shell am start --ef lat 29.84` 存的是 **float** extra，
 * 而 getDoubleExtra() 遇到 float 会直接返回默认值（不是类型转换！），
 * 结果 lat/lon 变成 0,0（非洲那边）。统一走这里读，float/double/String 都认。
 */
public final class Nums {

    private Nums() {
    }

    public static double d(Intent it, String key, double def) {
        if (it == null) {
            return def;
        }
        try {
            if (!it.hasExtra(key)) {
                return def;
            }
            Object o = it.getExtras().get(key);
            if (o instanceof Number) {
                return ((Number) o).doubleValue();
            }
            if (o != null) {
                return Double.parseDouble(o.toString().trim());
            }
        } catch (Throwable ignore) {
        }
        return def;
    }

    public static long l(Intent it, String key, long def) {
        if (it == null) {
            return def;
        }
        try {
            if (!it.hasExtra(key)) {
                return def;
            }
            Object o = it.getExtras().get(key);
            if (o instanceof Number) {
                return ((Number) o).longValue();
            }
            if (o != null) {
                return Long.parseLong(o.toString().trim());
            }
        } catch (Throwable ignore) {
        }
        return def;
    }
}
