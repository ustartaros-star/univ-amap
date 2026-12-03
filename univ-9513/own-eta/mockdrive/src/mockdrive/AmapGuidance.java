package com.mockdrive;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;

/**
 * 监听高德车机版的导航广播（AUTONAVI_STANDARD_BROADCAST_SEND, KEY_TYPE=10001），
 * 实时拿「到下一动作距离 / 剩余全程 / 转向图标 / 当前路名 / 限速 / 服务区」等引导数据。
 *
 * 关键字段（导航态实测，广播约 1Hz，每次连发 3 条给不同接收方）：
 *   SEG_REMAIN_DIS       到下一个诱导点（转弯/出口）的距离，米
 *   ROUTE_REMAIN_DIS     到终点剩余距离，米
 *   ROUTE_ALL_DIS        全程距离，米
 *   NEW_ICON / ICON      下一个动作图标（转向类型）
 *   CUR_ROAD_NAME        当前道路名
 *   NEXT_ROAD_NAME       下一段道路名
 *   LIMITED_SPEED        当前限速，-1 表示无
 *   SAPA_NAME / SAPA_DIST 服务区
 *   endPOILatitude/Longitude 目的地坐标（用于对齐/日志）
 *
 * 注意：CAR_LATITUDE/CAR_LONGITUDE 在 9.5.0.600013 上恒为 0，不要用。
 */
public final class AmapGuidance {

    private static final String TAG = "MockDrive";
    public static final String ACTION = "AUTONAVI_STANDARD_BROADCAST_SEND";
    public static final int KEY_GUIDE_INFO = 10001;

    /** 最近一条 10001 的时间（elapsedRealtime）。0 = 还没收到。 */
    public static volatile long stampMs = 0;
    public static volatile int segRemainDis = -1;
    public static volatile int routeRemainDis = -1;
    public static volatile int routeAllDis = -1;
    public static volatile int routeRemainTime = -1;
    public static volatile int icon = -1;
    public static volatile int newIcon = -1;
    public static volatile int nextNextTurnIcon = -1;
    public static volatile int limitedSpeed = -1;
    public static volatile int curSpeed = -1;
    public static volatile String curRoad = "";
    public static volatile String nextRoad = "";
    public static volatile String sapaName = "";
    public static volatile int sapaDist = -1;
    public static volatile String etaText = "";
    public static volatile double endLat = 0;
    public static volatile double endLon = 0;
    public static volatile String endPoiName = "";
    public static volatile int count = 0;

    private static BroadcastReceiver recv;

    private AmapGuidance() {
    }

    public static synchronized void start(Context ctx) {
        if (recv != null) {
            return;
        }
        recv = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent it) {
                try {
                    parse(it);
                } catch (Throwable t) {
                    Log.w(TAG, "AmapGuidance parse failed", t);
                }
            }
        };
        IntentFilter f = new IntentFilter(ACTION);
        f.setPriority(1000);
        try {
            ctx.getApplicationContext().registerReceiver(recv, f);
            Log.i(TAG, "AmapGuidance receiver registered");
        } catch (Throwable t) {
            Log.e(TAG, "AmapGuidance register failed", t);
            recv = null;
        }
    }

    public static synchronized void stop(Context ctx) {
        if (recv == null) {
            return;
        }
        try {
            ctx.getApplicationContext().unregisterReceiver(recv);
        } catch (Throwable ignore) {
        }
        recv = null;
        Log.i(TAG, "AmapGuidance receiver unregistered");
    }

    /** 最近 maxAgeMs 内有没有收到高德引导数据。 */
    public static boolean fresh(long maxAgeMs) {
        return stampMs > 0 && (SystemClock.elapsedRealtime() - stampMs) <= maxAgeMs;
    }

    /** 是否处于导航态（有剩余距离）。 */
    public static boolean navigating() {
        return fresh(5000) && routeRemainDis >= 0 && segRemainDis >= 0;
    }

    private static void parse(Intent it) {
        if (it == null) {
            return;
        }
        Bundle b = it.getExtras();
        if (b == null) {
            return;
        }
        if (intOf(b.get("KEY_TYPE"), -1) != KEY_GUIDE_INFO) {
            return;
        }
        segRemainDis = intOf(b.get("SEG_REMAIN_DIS"), -1);
        routeRemainDis = intOf(b.get("ROUTE_REMAIN_DIS"), -1);
        routeAllDis = intOf(b.get("ROUTE_ALL_DIS"), -1);
        routeRemainTime = intOf(b.get("ROUTE_REMAIN_TIME"), -1);
        newIcon = intOf(b.get("NEW_ICON"), -1);
        icon = intOf(b.get("ICON"), -1);
        nextNextTurnIcon = intOf(b.get("NEXT_NEXT_TURN_ICON"), -1);
        limitedSpeed = intOf(b.get("LIMITED_SPEED"), -1);
        curSpeed = intOf(b.get("CUR_SPEED"), -1);
        curRoad = strOf(b.get("CUR_ROAD_NAME"));
        nextRoad = strOf(b.get("NEXT_ROAD_NAME"));
        sapaName = strOf(b.get("SAPA_NAME"));
        sapaDist = intOf(b.get("SAPA_DIST"), -1);
        etaText = strOf(b.get("ETA_TEXT"));
        endPoiName = strOf(b.get("endPOIName"));
        endLat = dblOf(b.get("endPOILatitude"), 0);
        endLon = dblOf(b.get("endPOILongitude"), 0);
        stampMs = SystemClock.elapsedRealtime();
        count++;
    }

    private static int intOf(Object o, int def) {
        if (o == null) {
            return def;
        }
        try {
            if (o instanceof Number) {
                return ((Number) o).intValue();
            }
            return Integer.parseInt(o.toString().trim());
        } catch (Throwable t) {
            return def;
        }
    }

    private static double dblOf(Object o, double def) {
        if (o == null) {
            return def;
        }
        try {
            if (o instanceof Number) {
                return ((Number) o).doubleValue();
            }
            String s = o.toString().trim();
            if (s.length() == 0 || "null".equalsIgnoreCase(s)) {
                return def;
            }
            return Double.parseDouble(s);
        } catch (Throwable t) {
            return def;
        }
    }

    private static String strOf(Object o) {
        if (o == null) {
            return "";
        }
        String s = o.toString();
        return "null".equalsIgnoreCase(s) ? "" : s;
    }
}
