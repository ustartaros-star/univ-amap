package com.dsheta;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.lang.reflect.Method;

/**
 * 高德车道回调 → LaneBarOverlay。
 *
 * 入口（由 smali 钩子调用）：
 *   AndroidWidgetNavi.onShowNaviLaneInfo   -> onNaviLaneInfo(Object)
 *   AndroidWidgetNavi.onHideNaviLaneInfo   -> onHide(int scene)
 *   AndroidWidgetCruise.onShowCruiseLaneInfo -> onCruiseLaneInfo(Object)
 *   AndroidWidgetCruise.onHideCruiseLaneInfo -> onHide()
 *   se.setLaneInfo / nm.n / ob.l           -> onGenericLaneInfo(Object)
 */
public final class LaneBridge {

    private static final String TAG = "DshEta";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static String lastKey = "";
    private static String lastDriveWayKey = "";
    private static volatile int driveWayEvents = 0;

    /** 车机协议车道数据（AndroidProtocolExe.sendDriveWayInfo，native -> Java）。 */
    public static void onDriveWayInfo(Object data) {
        try {
            if (data == null) {
                Log.w(TAG, "driveway cb null");
                return;
            }
            driveWayEvents++;
            Class<?> c = data.getClass();
            boolean en = bfield(c, data, "isEnable");
            int size = ifield(c, data, "size");
            java.util.List<?> list = null;
            try {
                java.lang.reflect.Method m = c.getMethod("getDrivewayList");
                Object o = m.invoke(data);
                if (o instanceof java.util.List) {
                    list = (java.util.List<?>) o;
                }
            } catch (Throwable ignore) {
            }
            int n = list == null ? 0 : list.size();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < n && i < 12; i++) {
                Object it = list.get(i);
                if (it == null) {
                    continue;
                }
                Class<?> ic = it.getClass();
                sb.append(i).append(':')
                        .append(ifield(ic, it, "number")).append('/')
                        .append(ifield(ic, it, "laneBackIcon")).append('/')
                        .append(ifield(ic, it, "extFlag")).append('/')
                        .append(bfield(ic, it, "trafficLaneAdvised") ? 1 : 0).append('/')
                        .append(ifield(ic, it, "trafficLaneExtendedNew")).append('/')
                        .append(ifield(ic, it, "trafficLaneType")).append(' ');
            }
            String key = en + "/" + size + "/" + n + "/" + sb;
            if (!key.equals(lastDriveWayKey)) {
                lastDriveWayKey = key;
                Log.w(TAG, "driveway en=" + en + " size=" + size + " n=" + n + " [" + sb + "]");
            }
        } catch (Throwable t) {
            Log.w(TAG, "driveway cb failed", t);
        }
    }

    static int driveWayEventCount() {
        return driveWayEvents;
    }

    static String lastDriveWay() {
        return lastDriveWayKey;
    }

    private static int ifield(Class<?> c, Object o, String name) {
        try {
            return c.getField(name).getInt(o);
        } catch (Throwable t) {
            return -999;
        }
    }

    private static boolean bfield(Class<?> c, Object o, String name) {
        try {
            return c.getField(name).getBoolean(o);
        } catch (Throwable t) {
            return false;
        }
    }

    private LaneBridge() {
    }

    public static void onNaviLaneInfo(Object laneInfo) {
        dispatch(laneInfo, true);
    }

    public static void onCruiseLaneInfo(Object laneInfo) {
        dispatch(laneInfo, false);
    }

    public static void onGenericLaneInfo(Object laneInfo) {
        dispatch(laneInfo, isInNavi());
    }

    /** 巡航车道隐藏：只记录，避免巡航过程中频繁隐藏造成闪烁。 */
    public static void onHide() {
        try {
            Log.w(TAG, "lane hide cb (cruise)");
            LaneBarOverlay.onCruiseHideSignal();
        } catch (Throwable ignore) {
        }
    }

    /**
     * 导航车道隐藏。scene=0 是真正隐藏（原逻辑会清空车道数据并重置 widget），
     * scene=1 只是清 se 的 laneInfo（瞬时），不能当作隐藏。
     */
    public static void onHide(int scene) {
        try {
            Log.w(TAG, "lane hide cb scene=" + scene);
            if (scene == 0) {
                LaneBarOverlay.onHideSignal();
            }
        } catch (Throwable ignore) {
        }
    }

    private static void dispatch(Object laneInfo, boolean navi) {
        try {
            if (laneInfo == null) {
                /* 高德隐藏车道时会 se.setLaneInfo(null)：这里不能立刻清空，
                   否则巡航里每次 show 后紧跟的 null 会把车道条闪没。真正的隐藏走
                   onHide(scene=0) 的延迟信号 / 退出导航。 */
                return;
            }
            Class<?> c = laneInfo.getClass();
            final int[] back = (int[]) get(c, laneInfo, "backLane");
            final int[] front = (int[]) get(c, laneInfo, "frontLane");
            final int[] ext = (int[]) get(c, laneInfo, "extFlags");
            final int[] extLane = (int[]) get(c, laneInfo, "extensionLane");
            final boolean[] rec = (boolean[]) get(c, laneInfo, "recommend");

            if (front == null || front.length == 0) {
                postClear();
                return;
            }
            String key = navi + "/" + java.util.Arrays.toString(front) + "/"
                    + java.util.Arrays.toString(rec);
            if (!key.equals(lastKey)) {
                lastKey = key;
                DshLog.w("Lane", "cb navi=" + navi + " front="
                        + java.util.Arrays.toString(front) + " rec="
                        + java.util.Arrays.toString(rec));
                Log.w(TAG, "lane cb navi=" + navi
                        + " front=" + java.util.Arrays.toString(front)
                        + " back=" + (back == null ? "null" : java.util.Arrays.toString(back))
                        + " ext=" + (ext == null ? "null" : java.util.Arrays.toString(ext))
                        + " extLane=" + (extLane == null ? "null" : java.util.Arrays.toString(extLane))
                        + " rec=" + (rec == null ? "null" : java.util.Arrays.toString(rec)));
            }
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    LaneBarOverlay.update(back, front, ext, rec, navi);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "lane dispatch failed", t);
        }
    }

    private static void postClear() {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                LaneBarOverlay.clear();
            }
        });
    }

    private static Object get(Class<?> c, Object obj, String field) {
        try {
            java.lang.reflect.Field f = c.getField(field);
            return f.get(obj);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean isInNavi() {
        /* v307：优先用 native OnStartNavi/OnEndStopNavi 钩子维护的精确状态，
         * 避免导航刚结束时反射 isInNavi() 仍为 true，把巡航车道当导航态（用 co 残留覆盖）。 */
        try {
            return EtaBootstrap.navActive;
        } catch (Throwable ignore) {
        }
        try {
            Class<?> cls = Class.forName("com.autonavi.amapauto.widget.jni.AndroidWidgetNavi");
            Method m = cls.getMethod("isInNavi");
            Object v = m.invoke(null);
            return v instanceof Boolean && (Boolean) v;
        } catch (Throwable t) {
            return false;
        }
    }
}
