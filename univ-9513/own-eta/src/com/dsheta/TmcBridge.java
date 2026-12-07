package com.dsheta;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * 全程路况数据桥（自绘全程路况条）。
 *
 * 入口（smali 钩子）：
 *   AndroidProtocolExe.sendTmcSegment(TmcSegmentData) -> TmcBridge.onTmcSegment(Object)
 *
 * TmcSegmentData: isTmcEnabled/size/totalDistance/resiDistance/finishDstance/totalTime/remainTime/getTmcinfos()
 * TmcInfoData:    number/status/percent/distance/travelTime
 */
public final class TmcBridge {

    private static final String TAG = "DshEta";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static String lastKey = "";

    private TmcBridge() {
    }

    /** native/smali 回调入口。 */
    public static void onTmcSegment(Object data) {
        try {
            if (data == null) {
                RouteTrafficBarOverlay.hide();
                return;
            }
            Class<?> c = data.getClass();
            boolean enabled = boolField(c, data, "isTmcEnabled");
            int total = intField(c, data, "totalDistance");
            int remain = intField(c, data, "resiDistance");
            int finish = intField(c, data, "finishDstance");
            int totalTime = intField(c, data, "totalTime");
            int remainTime = intField(c, data, "remainTime");
            List<?> list = listField(c, data, "getTmcinfos");
            int n = list == null ? 0 : list.size();
            int[] status = new int[n];
            float[] percent = new float[n];
            int[] distance = new int[n];
            StringBuilder sb = new StringBuilder();
            float sumP = 0f;
            for (int i = 0; i < n; i++) {
                Object it = list.get(i);
                if (it == null) {
                    continue;
                }
                Class<?> ic = it.getClass();
                status[i] = intField(ic, it, "status");
                percent[i] = floatField(ic, it, "percent");
                distance[i] = intField(ic, it, "distance");
                sumP += percent[i];
                sb.append(i).append(':').append(status[i]).append('/')
                        .append(String.format(java.util.Locale.US, "%.3f", percent[i])).append('/')
                        .append(distance[i]).append(' ');
            }
            String key = enabled + "/" + total + "/" + finish + "/" + n + "/" + sb;
            if (!key.equals(lastKey)) {
                lastKey = key;
                Log.w(TAG, "tmc en=" + enabled + " total=" + total + " remain=" + remain
                        + " finish=" + finish + " tt=" + totalTime + " rt=" + remainTime
                        + " n=" + n + " [" + sb + "]");
                DshLog.w("Tmc", "en=" + enabled + " total=" + total + " finish=" + finish
                        + " n=" + n + " [" + sb + "]");
            }
            if (!enabled || total <= 0 || n == 0) {
                RouteTrafficBarOverlay.hide();
                return;
            }
            /* percent 合计归一（高德有时不是严格 1.0） */
            if (sumP > 0.01f) {
                float scale = 1f / sumP;
                for (int i = 0; i < n; i++) {
                    percent[i] *= scale;
                }
            }
            final int[] st = status;
            final float[] pc = percent;
            final int[] dis = distance;
            final int tot = total;
            final int fin = finish;
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    RouteTrafficBarOverlay.update(st, pc, dis, tot, fin);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "tmc segment failed", t);
            DshLog.w("Tmc", "parse failed: " + t);
        }
    }

    /* ---------------- 反射工具（字段优先，getter 兜底） ---------------- */

    private static int intField(Class<?> c, Object o, String name) {
        try {
            Field f = c.getField(name);
            Object v = f.get(o);
            if (v instanceof Number) {
                return ((Number) v).intValue();
            }
        } catch (Throwable ignore) {
        }
        try {
            Method m = c.getMethod("get" + Character.toUpperCase(name.charAt(0)) + name.substring(1));
            Object v = m.invoke(o);
            if (v instanceof Number) {
                return ((Number) v).intValue();
            }
        } catch (Throwable ignore) {
        }
        return 0;
    }

    private static float floatField(Class<?> c, Object o, String name) {
        try {
            Field f = c.getField(name);
            Object v = f.get(o);
            if (v instanceof Number) {
                return ((Number) v).floatValue();
            }
        } catch (Throwable ignore) {
        }
        try {
            Method m = c.getMethod("get" + Character.toUpperCase(name.charAt(0)) + name.substring(1));
            Object v = m.invoke(o);
            if (v instanceof Number) {
                return ((Number) v).floatValue();
            }
        } catch (Throwable ignore) {
        }
        return 0f;
    }

    private static boolean boolField(Class<?> c, Object o, String name) {
        try {
            Field f = c.getField(name);
            Object v = f.get(o);
            if (v instanceof Boolean) {
                return (Boolean) v;
            }
            if (v instanceof Number) {
                return ((Number) v).intValue() != 0;
            }
        } catch (Throwable ignore) {
        }
        return false;
    }

    private static List<?> listField(Class<?> c, Object o, String methodName) {
        try {
            Method m = c.getMethod(methodName);
            Object v = m.invoke(o);
            if (v instanceof List) {
                return (List<?>) v;
            }
        } catch (Throwable ignore) {
        }
        try {
            Field f = c.getField("tmcinfos");
            Object v = f.get(o);
            if (v instanceof List) {
                return (List<?>) v;
            }
        } catch (Throwable ignore) {
        }
        return null;
    }
}
