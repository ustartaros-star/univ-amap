package com.dsheta;

import android.graphics.Bitmap;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * 高德进程内回调桥（生产版）。
 *
 * smali 挂钩点：oc.c(Lec;) —— 高德"新协议"消息分发入口，每秒一次；
 * Ec 的子类 oo 内部持有 GuideInfoProtocolData（字段 d）。
 * 从该对象获取官方转向图标：
 *   1) getTurnIconBitmap()（部分路径为空）；
 *   2) getOnlineIcon() —— 高德官方在线箭头图标（标准 32 位 BMP 字节），自己解码。
 * 取到后交给 NavCardOverlay 绘制，不再用指令码自绘近似箭头。
 */
public final class GuideBridge {

    private static final String TAG = "DshEta";

    private static volatile boolean loggedCall = false;
    private static volatile boolean loggedNull = false;
    private static volatile boolean loggedOk = false;
    static volatile android.content.Context appCtx;

    private GuideBridge() {
    }

    /** 由 oc.c(Ec) 的 smali 挂钩调用。 */
    public static void onOoInstance(Object oo) {
        if (oo == null) {
            return;
        }
        try {
            Field f = oo.getClass().getDeclaredField("d");
            f.setAccessible(true);
            Object data = f.get(oo);
            if (data != null) {
                onGuideInfo(data);
            }
        } catch (Throwable ignore) {
            // 其它轻量消息（无 d 字段）直接忽略
        }
    }

    /** 从 GuideInfoProtocolData 取官方转向图标位图。 */
    public static void onGuideInfo(Object d) {
        if (d == null) {
            return;
        }
        try {
            NativeBridge.crumb("J.guide", 0);
            if (!loggedCall) {
                loggedCall = true;
                Log.w(TAG, "guide callback: " + d.getClass().getName());
            }
            Bitmap bmp = null;
            try {
                Method m = d.getClass().getMethod("getTurnIconBitmap");
                Object o = m.invoke(d);
                if (o instanceof Bitmap) {
                    bmp = (Bitmap) o;
                }
            } catch (Throwable ignore) {
            }
            if (bmp == null) {
                bmp = decodeOnlineIcon(d);
            }
            if (bmp != null) {
                NavCardOverlay.setIconBitmap(bmp);
                if (!loggedOk) {
                    loggedOk = true;
                    Log.w(TAG, "official turn icon ready: " + bmp.getWidth() + "x" + bmp.getHeight());
                }
            } else if (!loggedNull) {
                loggedNull = true;
                Log.w(TAG, "turn icon unavailable (bitmap null / online icon empty)");
            }
            logIconInfo(d);
            int limited = intOf(call(d, "getLimitedSpeed"));
            String roadName = str(call(d, "getCurRoadName"));
            if (limited > 0 || roadName.length() > 0) {
                SpeedLimitOverlay.updatePartial(limited, roadName);
            }
            /* v256：超速红边（纯 Java）——电子眼/限速/车速数据 */
            try {
                int curSpeed = intOf(call(d, "getCurSpeed"));
                int limitedV = intOf(call(d, "getLimitedSpeed"));
                int camSpeed = intOf(call(d, "getCameraSpeed"));
                int camDist = intOf(call(d, "getCameraDist"));
                int camType = intOf(call(d, "getCameraType"));
                int extraSpeed = intOf(call(d, "getCameraExtraSpeed"));
                int extraDist = intOf(call(d, "getCameraExtraDist"));
                /* v272/v273：只记录有效且有变化的电子眼数据；无效/重复采样不打印 */
                boolean valid = curSpeed >= 0;
                if (!valid) {
                    /* v274：无效采样最多 1 次/分钟，避免每秒刷屏 */
                    long nowInv = android.os.SystemClock.elapsedRealtime();
                    if (nowInv - lastOvsInvalidLogMs > 60000) {
                        lastOvsInvalidLogMs = nowInv;
                        DshLog.w("OvsData", "guide data invalid (skip, <=1/min)");
                    }
                } else {
                    /* 电子眼不在范围内时 camState=0；出现/消失才变化 */
                    int camState = (camDist > 0)
                            ? (1 | ((camType & 0xff) << 1) | ((camSpeed > 0 ? 1 : 0) << 9)
                               | ((limitedV > 0 ? 1 : 0) << 10))
                            : 0;
                    long nowOvs = android.os.SystemClock.elapsedRealtime();
                    boolean camChanged = (camState != lastOvsCamState
                            || Math.abs(curSpeed - lastOvsSpeed) >= 10
                            || Math.abs(camSpeed - lastOvsCamSpeed) >= 10);
                    if (camChanged || nowOvs - lastOvsLogMs > 20000) {
                        lastOvsCamState = camState;
                        lastOvsSpeed = curSpeed;
                        lastOvsCamSpeed = camSpeed;
                        lastOvsLogMs = nowOvs;
                        DshLog.w("OvsData", "speed=" + curSpeed + " limit=" + limitedV
                                + " camSpeed=" + camSpeed + " camDist=" + camDist
                                + " camType=" + camType);
                    }
                }            } catch (Throwable ignore) {
            }            String sapaName = str(call(d, "getSapaName"));
            String sapaAuto = str(call(d, "getSapaDistAuto"));
            int sapaDist = intOf(call(d, "getSapaDist"));
            String nextSapaName = str(call(d, "getNextSapaName"));
            String nextSapaAuto = str(call(d, "getNextSapaDistAuto"));
            int nextSapaDist = intOf(call(d, "getNextSapaDist"));
            if (sapaName.length() > 0 || nextSapaName.length() > 0) {
                ServiceAreaOverlay.updatePartial(sapaName,
                        sapaAuto.length() > 0 ? sapaAuto : fmtDist(sapaDist),
                        nextSapaName,
                        nextSapaAuto.length() > 0 ? nextSapaAuto : fmtDist(nextSapaDist));
            }
        } catch (Throwable t) {
            Log.w(TAG, "onGuideInfo failed: " + t);
        }
    }

    private static String fmtDist(int m) {
        if (m < 0) {
            return "";
        }
        return m >= 1000 ? String.format(java.util.Locale.US, "%.1f公里", m / 1000.0)
                : m + "米";
    }

    private static volatile int lastOvsSpeed = -1;
    private static volatile int lastOvsCamDist = -1;
    private static volatile int lastOvsCamSpeed = -1;
    private static volatile int lastOvsCamState = -1;
    private static volatile long lastOvsLogMs = 0L;
    private static volatile long lastOvsInvalidLogMs = 0L;

    private static volatile String lastIconKey = "";

    /** 诊断：当前转向指令码 / 在线图标长度 / addIcon / 下下个图标码。 */
    private static void logIconInfo(Object d) {
        try {
            int icon = intOf(call(d, "getIcon"));
            Object on = call(d, "getOnlineIcon");
            int onlineLen = on instanceof byte[] ? ((byte[]) on).length : -1;
            String add = str(call(d, "getAddIcon"));
            int nn = intOf(call(d, "getNextNextTurnIcon"));
            String key = icon + "|" + onlineLen + "|" + add + "|" + nn;
            if (!key.equals(lastIconKey)) {
                lastIconKey = key;
                Log.w(TAG, "iconInfo: icon=" + icon + " onlineLen=" + onlineLen
                        + " addIcon='" + add + "' nextNextIcon=" + nn);
            }
        } catch (Throwable ignore) {
        }
    }

    private static volatile String lastNextKey = "";

    /** 调试：了解"下下段"可用字段（随后距离/下下个转向图标等）。 */
    private static void logNextInfo(Object d) {
        try {
            String nextRoad = str(call(d, "getNextRoadName"));
            String nextNextRoad = str(call(d, "getNextNextRoadName"));
            int nextNextIcon = intOf(call(d, "getNextNextTurnIcon"));
            String nextNextAddIcon = str(call(d, "getNextNextAddIcon"));
            int nextSegDis = intOf(call(d, "getNextSegRemainDis"));
            String nextSegDisAuto = str(call(d, "getNextSegRemainDisAuto"));
            int nextSegTime = intOf(call(d, "getNextSegRemainTime"));
            String nextSapaName = str(call(d, "getNextSapaName"));
            String nextSapaDistAuto = str(call(d, "getNextSapaDistAuto"));
            int nextSapaType = intOf(call(d, "getNextSapaType"));
            String key = nextRoad + "|" + nextNextRoad + "|" + nextNextIcon + "|"
                    + nextNextAddIcon + "|" + nextSegDis + "|" + nextSegDisAuto + "|"
                    + nextSegTime + "|" + nextSapaName + "|" + nextSapaDistAuto + "|" + nextSapaType;
            if (!key.equals(lastNextKey)) {
                lastNextKey = key;
                Log.w(TAG, "nextInfo: nextRoad='" + nextRoad + "' nextNextRoad='"
                        + nextNextRoad + "' nextNextIcon=" + nextNextIcon
                        + " nextNextAddIcon='" + nextNextAddIcon + "' nextSegDis=" + nextSegDis
                        + " nextSegAuto='" + nextSegDisAuto + "' nextSegTime=" + nextSegTime
                        + " nextSapa='" + nextSapaName + "'/" + nextSapaDistAuto
                        + " type=" + nextSapaType);
            }
        } catch (Throwable ignore) {
        }
    }

    private static Object call(Object o, String name) {
        try {
            Method m = o.getClass().getMethod(name);
            m.setAccessible(true);
            return m.invoke(o);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static int intOf(Object o) {
        return o instanceof Integer ? (Integer) o : -1;
    }

    /** 解析高德官方在线箭头图标（标准 32 位 BMP）。 */
    private static Bitmap decodeOnlineIcon(Object d) {
        try {
            Method m = d.getClass().getMethod("getOnlineIcon");
            Object o = m.invoke(d);
            if (!(o instanceof byte[])) {
                return null;
            }
            byte[] arr = (byte[]) o;
            if (arr.length < 54) {
                return null;
            }
            Bitmap bm = decodeBmp(arr);
            if (bm == null) {
                bm = android.graphics.BitmapFactory.decodeByteArray(arr, 0, arr.length);
            }
            return bm;
        } catch (Throwable ignore) {
            return null;
        }
    }

    /** 解析 32/24 位 BMP（支持 top-down 负高度）。 */
    private static Bitmap decodeBmp(byte[] a) {
        if (a == null || a.length < 54 || a[0] != 'B' || a[1] != 'M') {
            return null;
        }
        int dataOff = le32(a, 10);
        int w = le32(a, 18);
        int hRaw = le32(a, 22);
        int bpp = le16(a, 28);
        boolean topDown = hRaw < 0;
        int h = Math.abs(hRaw);
        if (w <= 0 || h <= 0 || w > 4096 || h > 4096) {
            return null;
        }
        if (bpp != 32 && bpp != 24) {
            return null;
        }
        int bytesPerPx = bpp / 8;
        int rowSize = ((w * bpp + 31) / 32) * 4;
        if (dataOff + rowSize * h > a.length) {
            return null;
        }
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            int srcRow = topDown ? y : (h - 1 - y);
            int base = dataOff + srcRow * rowSize;
            for (int x = 0; x < w; x++) {
                int o = base + x * bytesPerPx;
                int b = a[o] & 0xFF;
                int g = a[o + 1] & 0xFF;
                int r = a[o + 2] & 0xFF;
                int al = bytesPerPx == 4 ? (a[o + 3] & 0xFF) : 0xFF;
                px[y * w + x] = (al << 24) | (r << 16) | (g << 8) | b;
            }
        }
        Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bm.setPixels(px, 0, w, 0, 0, w, h);
        return bm;
    }

    private static int le16(byte[] a, int off) {
        return (a[off] & 0xFF) | ((a[off + 1] & 0xFF) << 8);
    }

    private static int le32(byte[] a, int off) {
        return (a[off] & 0xFF) | ((a[off + 1] & 0xFF) << 8)
                | ((a[off + 2] & 0xFF) << 16) | ((a[off + 3] & 0xFF) << 24);
    }
}
