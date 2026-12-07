package com.dsheta;

import android.content.BroadcastReceiver;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * 自启动入口：作为 ContentProvider 随高德进程创建。
 * 1) 加载 ETA 卡配置（下次启动生效）；
 * 2) 注册导航广播接收器，把 ETA 数据交给 EtaOverlay 绘制；
 * 3) 注册调参广播接收器，接收「高德仪表调参」App 下发的 xy/缩放并持久化。
 */
public final class EtaBootstrap extends ContentProvider {

    static final String TAG = "DshEta";

    // 高德主动发出的导航广播
    static final String AMAP_STD_ACTION = "AUTONAVI_STANDARD_BROADCAST_SEND";
    static final int KEY_TYPE_NAVI = 10001;

    // 我们的调参协议（调参 App -> 高德）
    static final String CTRL_ACTION = "com.dsheta.ETA_CFG";
    static final String STATE_ACTION = "com.dsheta.ETA_CFG_STATE";
    static final String CMD = "CMD";
    static final String CMD_APPLY = "apply";
    static final String CMD_QUERY = "query";
    static final String CMD_RESET = "reset";
    static final String EX_X = "etaX";
    static final String EX_Y = "etaY";
    static final String EX_SCALE = "etaScale";
    static final String EX_NAV_X = "navX";
    static final String EX_NAV_Y = "navY";
    static final String EX_NAV_SCALE = "navScale";
    static final String EX_ALPHA = "etaAlpha";
    static final String EX_FG = "etaFg";
    static final String EX_BG = "etaBg";
    static final String EX_NAV_ALPHA = "navAlpha";
    static final String EX_NAV_FG = "navFg";
    static final String EX_NAV_BG = "navBg";
    static final String EX_LIM_X = "limX";
    static final String EX_LIM_Y = "limY";
    static final String EX_LIM_SCALE = "limScale";
    static final String EX_LIM_ALPHA = "limAlpha";
    static final String EX_LIM_FG = "limFg";
    static final String EX_LIM_BG = "limBg";
    static final String EX_SRV_X = "srvX";
    static final String EX_SRV_Y = "srvY";
    static final String EX_SRV_SCALE = "srvScale";
    static final String EX_SRV_FG = "srvFg";
    static final String EX_SRV_BG = "srvBg";
    static final String EX_SRV_ALPHA = "srvAlpha";
    static final String EX_SRV_SHOW = "srvShow";
    static final String EX_ETA_SHOW = "etaShow";
    static final String EX_NAV_SHOW = "navShow";
    static final String EX_LIM_SHOW = "limShow";
    static final String EX_DPI_MAIN = "dpiMain";
    static final String EX_DPI_INST = "dpiInst";
    static final String EX_MAP_SCALE = "mapScale";
    static final String EX_MAP_SCALE_MAIN = "mapScaleMain";
    static final String EX_LANE_SHOW = "laneShow";
    static final String EX_LANE_X = "laneX";
    static final String EX_LANE_Y = "laneY";
    static final String EX_LANE_SCALE = "laneScale";
    static final String EX_LANE_ALPHA = "laneAlpha";
    static final String EX_LANE_BG = "laneBg";
    static final String EX_LANE_FG = "laneFg";
    static final String EX_RESTART = "restartAmap";

    private static volatile boolean receiverRegistered = false;
    private static volatile long lastDataAt = 0L;
    private static volatile String lastSapaSig = "";
    private static volatile int lastRouteDis = -1;
    private static volatile int lastRemainDis = -1;
    private static volatile int lastSapaDistVal = -1;
    private static volatile int sapaStaleCount = 0;
    private static volatile boolean facHooksInstalled = false;
    private static volatile String lastSapaName = "";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final Runnable HIDE_TASK = new Runnable() {
        @Override
        public void run() {
            try {
                if (System.currentTimeMillis() - lastDataAt > 7000L) {
                    // 导航数据停止（退出导航/切换路线等）后 1 秒内隐藏三张卡
                    EtaOverlay.hide();
                    NavCardOverlay.hide();
                    SpeedLimitOverlay.hide();
                    ServiceAreaOverlay.hide();
                    RouteTrafficBarOverlay.hide();   /* v310 */
                    LaneBarOverlay.clear();
                } else {
                    MAIN.postDelayed(this, 250L);
                }
            } catch (Throwable ignore) {
            }
        }
    };

    /** native 导航开始信号（libhsl GuideInfoExport::OnStartNavi）。 */
    static void onNaviStartNative() {
        try {
            navActive = true;
            lastDataAt = System.currentTimeMillis();
            MAIN.removeCallbacks(HIDE_TASK);
            Log.w(TAG, "native navi start");
            NativeBridge.crumb("J.naviStart", 0);
            DshLog.w("NaviSignal", "navi start -> state active");
        } catch (Throwable ignore) {
        }
    }

    /** native 导航结束信号：立即隐藏 ETA/导航卡/服务区卡/限速卡（不再等 7 秒兜底）。 */
    static void onNaviEndNative() {
        try {
            navActive = false;
            MAIN.removeCallbacks(HIDE_TASK);
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        EtaOverlay.hide();
                        NavCardOverlay.hide();
                        SpeedLimitOverlay.hide();
                        ServiceAreaOverlay.hide();
                        RouteTrafficBarOverlay.hide();   /* v310 */
                        Log.w(TAG, "native navi end -> cards hidden");
                        NativeBridge.crumb("J.naviEnd", 0);
                        DshLog.w("NaviSignal", "native navi end -> cards hidden");
                    } catch (Throwable ignore) {
                    }
                }
            });
        } catch (Throwable ignore) {
        }
    }
    /** 供 base 层 smali 在 Application 初始化早期调用：加载 native 库并装视野钩子。 */
    public static void ensureLoaded() {
        try {
            Log.w(TAG, "native mode: " + NativeBridge.nativeMode());
        NativeBridge.ensureLoaded();
        } catch (Throwable ignore) {
        }
        try {
            NativeBridge.scheduleMainLaneHooks();
        } catch (Throwable ignore) {
        }
    }

    @Override
    public boolean onCreate() {
        try {
            Context ctx = getContext();
            if (ctx != null) {
                GuideBridge.appCtx = ctx.getApplicationContext();
        try {
            DshLog.installCrashHandler();
            DshLog.w("Boot", "module start nativeMode=" + NativeBridge.nativeMode()
                    + " logPath=" + DshLog.path());
        } catch (Throwable ignore) {
        }
                EtaConfig.load(ctx);
                OverlayControl.setAll(EtaConfig.overlayOff);   /* v303 */
                ensureReceiver(ctx);
                try {
                    String svgDir = ctx.getFilesDir().getAbsolutePath() + "/dsh_svg";
                    java.io.File sd = new java.io.File(svgDir);
                    if (!sd.exists()) {
                        sd.mkdirs();
                    }
                } catch (Throwable ignore) {
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "bootstrap failed", t);
        }
        try {
            Log.w(TAG, "native mode: " + NativeBridge.nativeMode());
        NativeBridge.ensureLoaded();
        } catch (Throwable ignore) {
        }
        try {
            writeScaleFile(EtaConfig.mapScale);
        } catch (Throwable ignore) {
        }
        /* 启动后延迟应用保存的副屏视野（引擎/副屏就绪需要时间）。
           用户改过副屏视野或开启了锁定才自动应用，避免每次启动都把地图拉回默认级别。 */
        if (EtaConfig.instLock || EtaConfig.lvInst != 15) {
            MAIN.postDelayed(new Runnable() {
                @Override
                public void run() {
                    applyInstLockConfig();
                }
            }, 9000L);
            MAIN.postDelayed(new Runnable() {
                @Override
                public void run() {
                    applyInstLockConfig();
                }
            }, 22000L);
        }
        /* 大灯联动服务：启动并下发配置（服务会自己再从 SharedPreferences 读一次） */
        startLampService();
        sendLampCfg();
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                startLampService();
                sendLampCfg();
            }
        }, 3000L);
        return true;
    }

    private static synchronized void ensureReceiver(Context ctx) {
        if (receiverRegistered) {
            return;
        }
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(AMAP_STD_ACTION);
            f.addAction(CTRL_ACTION);
            ctx.registerReceiver(new Receiver(), f);
            receiverRegistered = true;
            Log.w(TAG, "receiver registered (nav + ctrl)");
        } catch (Throwable t) {
            Log.w(TAG, "registerReceiver failed", t);
        }
    }

    private static final class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            try {
                if (intent == null) {
                    return;
                }
                String action = intent.getAction();
                if (AMAP_STD_ACTION.equals(action)) {
                    onNavi(context, intent);
                } else if (CTRL_ACTION.equals(action)) {
                    onCtrl(context, intent);
                }
            } catch (Throwable t) {
                Log.w(TAG, "onReceive failed", t);
            }
        }
    }

    private static void onNavi(Context context, Intent intent) {
        int keyType = intent.getIntExtra("KEY_TYPE", 0);
        if (keyType != KEY_TYPE_NAVI) {
            return;
        }
        int type = intent.getIntExtra("TYPE", -1);
        int remainDis = intent.getIntExtra("ROUTE_REMAIN_DIS", -1);
        String etaText = safe(intent.getStringExtra("ETA_TEXT"));
        String road = safe(intent.getStringExtra("CUR_ROAD_NAME"));

        // 导航卡（表头）数据
        String nextRoad = safe(intent.getStringExtra("NEXT_ROAD_NAME"));
        int segDis = intent.getIntExtra("SEG_REMAIN_DIS", -1);
        String segDisAuto = safe(intent.getStringExtra("SEG_REMAIN_DIS_AUTO"));
        int icon = intent.getIntExtra("ICON", 1);
        int newIcon = intent.getIntExtra("NEW_ICON", icon);
        String distText = segDisAuto.length() > 0 ? segDisAuto : formatDistance(segDis);

        // 下下段（"随后 xxx米" + 下下个转向图标）
        // 注意：NEXT_SEG_REMAIN_DIS 是"到第二个动作的累计距离"，
        // 主屏"随后"显示的是两段相减 = 下一个动作到再下一个动作的距离。
        int nextSegDis = intent.getIntExtra("NEXT_SEG_REMAIN_DIS", -1);
        String nextSegAuto = safe(intent.getStringExtra("NEXT_SEG_REMAIN_DIS_AUTO"));
        String nextNextRoad = safe(intent.getStringExtra("NEXT_NEXT_ROAD_NAME"));
        int nextNextIcon = intent.getIntExtra("NEXT_NEXT_TURN_ICON", -1);
        String addIconStr = safe(intent.getStringExtra("addIcon"));
        String nextNextAddIconStr = safe(intent.getStringExtra("nextNextAddIcon"));
        String nextDistText = "";
        int afterDis = -1;
        if (nextSegDis > 0 && segDis > 0) {
            afterDis = nextSegDis - segDis;
        } else if (nextSegDis > 0 && segDis <= 0) {
            afterDis = nextSegDis;
        }
        if (afterDis > 0) {
            nextDistText = "随后 " + formatDistance(afterDis);
        }

        int limitedSpeed = intent.getIntExtra("LIMITED_SPEED", -1);
        if (EtaConfig.limShow) {
            SpeedLimitOverlay.update(limitedSpeed, road);
        } else {
            SpeedLimitOverlay.hide();
        }

        // 服务区预告（广播字段：SAPA_* 第一个，NEXT_SAPA_* 第二个）
        // 注意：高德广播 Intent 会复用，未携带 SAPA_* 时可能残留上一路线数据，需要校验。
        String sapaName = safe(intent.getStringExtra("SAPA_NAME"));
        String sapaDistAuto = safe(intent.getStringExtra("SAPA_DIST_AUTO"));
        int sapaDist = intent.getIntExtra("SAPA_DIST", -1);
        String nextSapaName = safe(intent.getStringExtra("NEXT_SAPA_NAME"));
        String nextSapaDistAuto = safe(intent.getStringExtra("NEXT_SAPA_DIST_AUTO"));
        int nextSapaDist = intent.getIntExtra("NEXT_SAPA_DIST", -1);
        long nowSapa = System.currentTimeMillis();
        // 路线切换检测：剩余里程突然变大 → 视为新路线，清空旧服务区数据
        if (remainDis > 0 && lastRouteDis > 0 && remainDis > lastRouteDis + 1500) {
            lastSapaSig = "";
            sapaName = "";
            nextSapaName = "";
            sapaDist = -1;
            nextSapaDist = -1;
            sapaStaleCount = 0;
            lastSapaDistVal = -1;
        }
        if (remainDis > 0) {
            lastRouteDis = remainDis;
        }
        // 合理性校验：服务区距离不能超过剩余里程太多（残留旧数据时通常明显不合理）
        if (sapaDist > 0 && remainDis > 0 && sapaDist > remainDis + 3000) {
            sapaName = "";
            nextSapaName = "";
            sapaDist = -1;
            nextSapaDist = -1;
        }
        // 静止检测：剩余里程在减少但服务区距离一直不变 → 判定为残留数据
        if (sapaName.length() > 0 && sapaDist > 0 && remainDis > 0) {
            if (sapaDist == lastSapaDistVal && lastRemainDis > 0
                    && remainDis < lastRemainDis - 200) {
                sapaStaleCount++;
            } else {
                sapaStaleCount = 0;
            }
            lastSapaDistVal = sapaDist;
            lastRemainDis = remainDis;
            if (sapaStaleCount >= 3) {
                Log.w(TAG, "sapa stale detected, clearing");
                lastSapaSig = "";
                sapaName = "";
                nextSapaName = "";
                sapaDist = -1;
                nextSapaDist = -1;
                sapaStaleCount = 0;
                lastSapaDistVal = -1;
                ServiceAreaOverlay.hide();
            }
        }
        if (sapaName.length() > 0) {
            lastSapaName = sapaName;
        }
        if (lastSapaSig.length() == 0 || !lastSapaSig.equals(sapaName + "|" + sapaDist + "|"
                + nextSapaName + "|" + nextSapaDist)) {
            lastSapaSig = sapaName + "|" + sapaDist + "|" + nextSapaName + "|" + nextSapaDist;
            Log.w(TAG, "sapa: name='" + sapaName + "' dist=" + sapaDist
                    + " auto='" + sapaDistAuto + "' type=" + intent.getIntExtra("SAPA_TYPE", -1)
                    + " num=" + intent.getIntExtra("SAPA_NUM", -1)
                    + " | next='" + nextSapaName + "' dist=" + nextSapaDist
                    + " auto='" + nextSapaDistAuto + "'"
                    + " nextType=" + intent.getIntExtra("NEXT_SAPA_TYPE", -1));
        }
        // 设施图标：在线 childInfos 数据（异步提取+解析）
        if (sapaName.length() > 0) {
            SapaFacilities.refresh(context, sapaName);
        }
        if (nextSapaName.length() > 0 && !nextSapaName.equals(sapaName)) {
            SapaFacilities.refresh(context, nextSapaName);
        }
        SapaFacilities.SapaInfo facInfo0 = SapaFacilities.getInfo(sapaName);
        SapaFacilities.SapaInfo facInfo1 = SapaFacilities.getInfo(nextSapaName);
        int[] facRow0 = facInfo0 == null ? null : facInfo0.fac;
        int[] facRow1 = facInfo1 == null ? null : facInfo1.fac;
        boolean buildRow0 = facInfo0 != null && facInfo0.building;
        boolean buildRow1 = facInfo1 != null && facInfo1.building;
        if (!EtaConfig.srvShow) {
            ServiceAreaOverlay.hide();
        } else {
            ServiceAreaOverlay.update(context, sapaName,
                formatSapaKm(sapaDist),
                nextSapaName,
                formatSapaKm(nextSapaDist),
                    facRow0, facRow1, buildRow0, buildRow1);
        }

        boolean nav = isNavigating(type, remainDis, etaText);
        Log.w(TAG, "bc10001: type=" + type + " nav=" + nav + " dis=" + remainDis
                + " eta='" + etaText + "' road='" + road + "'"
                + " nextRoad='" + nextRoad + "' segDis=" + segDis
                + " segAuto='" + segDisAuto + "' icon=" + icon + " newIcon=" + newIcon);
        if (!nav) {
            EtaOverlay.hide();
            NavCardOverlay.hide();
            SpeedLimitOverlay.hide();
            ServiceAreaOverlay.hide();
            /* 只有在“导航→非导航”切换时才清车道条；
               巡航态高德每秒都发非导航广播，不能每次都清（会把巡航车道条闪没）。 */
            if (navActive) {
                navActive = false;
                LaneBarOverlay.clear();
            }
            MAIN.removeCallbacks(HIDE_TASK);
            return;
        }
        navActive = true;
        lastDataAt = System.currentTimeMillis();
        if (nextNextIcon > 0 || icon > 0) {
            Log.w(TAG, "turn icons: main=" + icon + " new=" + newIcon
                    + " nextNextRaw=" + intent.getIntExtra("NEXT_NEXT_TURN_ICON", -1)
                    + " nextNextConv=" + TurnIcons.convert(intent.getIntExtra("NEXT_NEXT_TURN_ICON", -1))
                    + " add='" + addIconStr + "'"
                    + " nnAdd='" + nextNextAddIconStr + "'");
            DshLog.w("NavIcons", "main=" + icon + " nextRaw=" + nextNextIcon
                    + " nextConv=" + TurnIcons.convert(nextNextIcon)
                    + " add='" + addIconStr + "' nnAdd='" + nextNextAddIconStr + "'");
        }
        if (EtaConfig.etaShow) {
            EtaOverlay.update(context, remainDis, etaText, road);
        } else {
            EtaOverlay.hide();
        }
        if (EtaConfig.navShow) {
            NavCardOverlay.update(context, distText, nextRoad, icon,
                    addIconStr, nextDistText, "", nextNextIcon, nextNextAddIconStr);
        } else {
            NavCardOverlay.hide();
        }
        MAIN.removeCallbacks(HIDE_TASK);
        MAIN.postDelayed(HIDE_TASK, 7000L);
    }







    /** 记录最近的 MainMapActivity（供悬浮地图插件恢复 SurfaceView 用）。 */
    private static volatile java.lang.ref.WeakReference<android.app.Activity> lastMapAct;
    /** 上一次广播是否处于导航态（用于只在导航结束时清一次车道条） */
    static boolean navActive;   /* v307：供 LaneBridge 判定当前是导航还是巡航（精确） */

    public static void noteMapActivity(android.app.Activity a) {
        try {
            if (a != null) {
                lastMapAct = new java.lang.ref.WeakReference<>(a);
            }
        } catch (Throwable ignore) {
        }
    }

    /**
     * 悬浮地图插件 showMap 前调用：从最近一次 MainMapActivity 重新抓取 map/ui SurfaceView
     * 并写回插件单例（反射），修复“SurfaceView 被清空后 showmap 永远失败”的问题。
     */
    public static void ensureFloatSurfaces() {
        try {
            captureFloatSurfaces();
        } catch (Throwable ignore) {
        }
    }

    public static boolean captureFloatSurfaces() {
        try {
            java.lang.ref.WeakReference<android.app.Activity> ref = lastMapAct;
            android.app.Activity a = ref != null ? ref.get() : null;
            if (a == null) {
                return false;
            }
            android.view.View m = a.findViewById(idMapSurface(a));
            android.view.View u = a.findViewById(idUiSurface(a));
            if (m == null || u == null) {
                return false;
            }
            Class<?> amv = Class.forName("com.autonavi.amapauto.plugin_float.AMapViewManage");
            Object inst = amv.getMethod("getInstance").invoke(null);
            amv.getMethod("setMapSurfaceView", android.view.SurfaceView.class).invoke(inst, m);
            amv.getMethod("setUiSurfaceView", android.view.SurfaceView.class).invoke(inst, u);
            android.view.ViewParent parent = m.getParent();
            amv.getMethod("setRootView", android.view.ViewGroup.class)
                    .invoke(inst, parent instanceof android.view.ViewGroup
                            ? (android.view.ViewGroup) parent : null);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }



    private static final String MS_PATH = "/sdcard/amapauto9/res/HmiRes/MultipleScreen.json";
    private static final String MS_ASSET = "res/HmiRes/MultipleScreen.json";


    private static final java.util.concurrent.atomic.AtomicBoolean restartScheduled =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    /** 通知调参器准备重启，然后自杀进程（调参器前台会自动重新拉起高德）。 */
    private static void requestRestart(final android.content.Context context) {
        try {
            android.content.Intent r = new android.content.Intent("com.dsheta.RESTART_AMAP");
            r.setPackage("com.dsheta.tuner");
            context.sendBroadcast(r);
            try {
                android.content.Intent la = new android.content.Intent();
                la.setClassName(context, "com.autonavi.auto.remote.fill.UsbFillActivity");
                la.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                android.app.PendingIntent pi = android.app.PendingIntent.getActivity(
                        context, 0x414D, la,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT
                                | android.app.PendingIntent.FLAG_IMMUTABLE);
                android.app.AlarmManager am =
                        (android.app.AlarmManager) context.getSystemService(
                                android.content.Context.ALARM_SERVICE);
                am.setExact(android.app.AlarmManager.RTC,
                        System.currentTimeMillis() + 2500L, pi);
                android.util.Log.w("DshEta", "restart alarm scheduled +2500ms");
            } catch (Throwable t) {
                android.util.Log.w("DshEta", "restart alarm failed", t);
            }
            android.util.Log.w("DshEta", "restartAmap requested, killing in 600ms");
        } catch (Throwable t) {
            android.util.Log.w("DshEta", "restartAmap broadcast failed", t);
        }
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    android.os.Process.killProcess(android.os.Process.myPid());
                } catch (Throwable ignore) {
                }
            }
        }, 600L);
    }


    /** 把视野级别写入文件，供 libdsheta.so 构造函数读取（绕过 JNI）。 */


    private static volatile boolean nativeForcedLoaded = false;

    /** 广播路径上显式加载 libdsheta.so：加载即执行 C 构造函数（装视野钩子）。 */
    static void loadNativeForReal() {
        android.content.Context c = GuideBridge.appCtx;
        if (c == null) {
            try {
                Object app = Class.forName("android.app.ActivityThread")
                        .getMethod("currentApplication").invoke(null);
                if (app instanceof android.content.Context) {
                    c = (android.content.Context) app;
                }
            } catch (Throwable ignore) {
            }
        }
        loadNativeForReal(c);
    }

    /** 供 base 层 smali（Application.onCreate）调用：尽早加载 so，让视野钩子先于配置解析生效。 */
    public static void loadNativeForReal(android.content.Context c) {
        if (nativeForcedLoaded) {
            return;
        }
        try {
            String dir = c.getApplicationInfo().nativeLibraryDir;
            String path = dir + "/libdsheta.so";
            System.load(path);
            nativeForcedLoaded = true;
            Log.w(TAG, "System.load ok: " + path);
        } catch (Throwable t) {
            Log.w(TAG, "System.load failed", t);
        }
    }

    /** 发 10116 小屏/全屏切换，促使 HMI 用新配置重建副屏。 */
    private static void postScreenRefresh(final android.content.Context ctx) {
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                sendExtScreen(ctx, 1);
            }
        }, 400L);
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                sendExtScreen(ctx, 2);
            }
        }, 1200L);
    }

    private static void sendExtScreen(android.content.Context ctx, int mode) {
        try {
            android.content.Intent i = new android.content.Intent(
                    "AUTONAVI_STANDARD_BROADCAST_RECV");
            i.setPackage("com.autonavi.amapauto");
            i.putExtra("KEY_TYPE", 10116);
            i.putExtra("EXTSCREEN_OPERATE_TYPE", 0);
            i.putExtra("EXTSCREEN_WINDOW_INFO", 1001);
            i.putExtra("EXTSCREEN_MODE_INFO", mode);
            ctx.sendBroadcast(i);
            android.util.Log.w(TAG, "extscreen mode=" + mode);
        } catch (Throwable t) {
            android.util.Log.w(TAG, "extscreen failed", t);
        }
    }

    /**
     * 应用「副屏（仪表）视野」。
     * 通过高德外部屏协议：setExternalScreenMapStatus(1001, level, 0, 1) + 动态级别锁定。
     * 主屏视野改由「主屏视野锁定（native）」控制，不再用 doOperaMap。
     * 幂等，可重复调用；启动时会延迟重试，等待地图引擎就绪。
     */
    static void applyViewLevels() {
        applyClusterView();
    }

    /** 副屏锁定期间的看守：定期重新下发级别（导航/切场景会把级别改掉）。 */
    private static final Runnable INST_WATCH = new Runnable() {
        @Override
        public void run() {
            try {
                if (EtaConfig.instLock) {
                    applyClusterView();
                    MAIN.postDelayed(this, 2000L);
                }
            } catch (Throwable ignore) {
            }
        }
    };

    /** 启动大灯联动服务（运行在 com.wt.n2048 进程）。 */
    static void startLampService() {
        try {
            Context ctx = GuideBridge.appCtx;
            if (ctx == null) {
                return;
            }
            Intent i = new Intent(ctx, LampBridgeService.class);
            i.setAction("com.dsheta.LAMP_START");
            ctx.startService(i);
            Log.w(TAG, "lamp service started");
        } catch (Throwable t) {
            Log.w(TAG, "start lamp service failed", t);
        }
    }

    /** 把日夜配置下发给大灯服务。 */
    static void sendLampCfg() {
        try {
            Context ctx = GuideBridge.appCtx;
            if (ctx == null) {
                return;
            }
            Intent i = new Intent("com.dsheta.LAMP_CFG");
            i.setPackage(ctx.getPackageName());
            i.putExtra("lampFollow", EtaConfig.dnLamp);
            i.putExtra("forceNight", EtaConfig.dnForce);
            i.putExtra("nightStart", EtaConfig.dnStart);
            i.putExtra("nightEnd", EtaConfig.dnEnd);
            ctx.sendBroadcast(i);
            Log.w(TAG, "lamp cfg sent lamp=" + EtaConfig.dnLamp + " force=" + EtaConfig.dnForce
                    + " " + EtaConfig.dnStart + "-" + EtaConfig.dnEnd);
        } catch (Throwable t) {
            Log.w(TAG, "send lamp cfg failed", t);
        }
    }

    /** 应用副屏视野：优先 native 直控（比例尺+俯仰，engine 5），失败时退回外部屏协议（仅比例尺）。 */
    static void applyInstLockConfig() {
        boolean ok = false;
        try {
            ok = NativeBridge.applyInstLock(EtaConfig.instLock, EtaConfig.lvInst,
                    EtaConfig.instPitch);
        } catch (Throwable t) {
            Log.w(TAG, "applyInstLockConfig native failed", t);
        }
        if (!ok) {
            applyClusterView();
            if (EtaConfig.instLock) {
                MAIN.removeCallbacks(INST_WATCH);
                MAIN.postDelayed(INST_WATCH, 2000L);
            }
        } else {
            MAIN.removeCallbacks(INST_WATCH);
        }
    }

    /** 应用副屏（仪表）视野：级别 + 是否锁定动态级别（外部屏协议，native 失败时兜底）。 */
    static void applyClusterView() {
        try {
            Class<?> cls = Class.forName("com.autonavi.amapauto.jni.protocol.AndroidProtocolExe");
            java.lang.reflect.Method status = cls.getMethod("setExternalScreenMapStatus",
                    int.class, int.class, int.class, int.class);
            status.invoke(null, 1001, EtaConfig.lvInst, 0, 1);
            java.lang.reflect.Method lock = cls.getMethod("setExternalScreenDynamicLevelLock",
                    int.class, boolean.class);
            lock.invoke(null, 1001, EtaConfig.instLock);
            Log.w(TAG, "applyView: cluster level=" + EtaConfig.lvInst
                    + " lock=" + EtaConfig.instLock);
        } catch (Throwable t) {
            Log.w(TAG, "applyView cluster failed", t);
        }
    }

    private static void writeScaleFile(int v) {
        try {
            java.io.File f = new java.io.File(
                    GuideBridge.appCtx.getFilesDir(), "map_scale.txt");
            java.io.FileOutputStream out = new java.io.FileOutputStream(f, false);
            try {
                out.write(String.valueOf(v).getBytes("UTF-8"));
                out.flush();
            } finally {
                out.close();
            }
            Log.w(TAG, "map_scale.txt = " + v);
        } catch (Throwable t) {
            Log.w(TAG, "writeScaleFile failed", t);
        }
    }

    /** 读取当前覆盖配置里的 MapScaleConfig（main=true 取 Widget，false 取 Large）。 */
    public static int readMapScale(boolean main) {
        try {
            java.io.File f = new java.io.File(MS_PATH);
            if (!f.exists()) {
                return 15;
            }
            String js = readText(f);
            org.json.JSONObject root = new org.json.JSONObject(js);
            org.json.JSONObject maps = root.optJSONObject("MapConfigs");
            if (maps != null) {
                java.util.Iterator<String> it = maps.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    if (main ? k.contains("Widget") : k.contains("Large")) {
                        return maps.optJSONObject(k).optInt("MapScaleConfig", 15);
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        return 15;
    }

    /** 写入覆盖配置：main=true 改 Widget 系列，否则 Large 系列；value<=0 恢复 15。 */
    public static void writeMapScale(android.content.Context ctx, int large, int main) {
        int vLarge = large <= 0 ? 15 : Math.max(5, Math.min(20, large));
        int vMain = main <= 0 ? 15 : Math.max(5, Math.min(20, main));
        try {
            java.io.File f = new java.io.File(MS_PATH);
            String js;
            if (f.exists()) {
                js = readText(f);
            } else {
                java.io.InputStream in = ctx.getAssets().open(MS_ASSET);
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bos.write(buf, 0, n);
                }
                in.close();
                js = new String(bos.toByteArray(), "UTF-8");
            }
            org.json.JSONObject root = new org.json.JSONObject(js);
            org.json.JSONObject maps = root.optJSONObject("MapConfigs");
            if (maps != null) {
                java.util.Iterator<String> it = maps.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    org.json.JSONObject m = maps.optJSONObject(k);
                    if (m == null || !m.has("MapScaleConfig")) {
                        continue;
                    }
                    if (k.contains("Large")) {
                        m.put("MapScaleConfig", vLarge);
                    } else if (k.contains("Widget")) {
                        m.put("MapScaleConfig", vMain);
                    }
                }
            }
            f.getParentFile().mkdirs();
            java.io.FileWriter w = new java.io.FileWriter(f, false);
            try {
                w.write(root.toString(2));
            } finally {
                w.close();
            }
            android.util.Log.w("DshEta", "mapScale written: large=" + vLarge + " main=" + vMain);
        } catch (Throwable t) {
            android.util.Log.w("DshEta", "writeMapScale failed", t);
        }
    }

    private static String readText(java.io.File f) throws Exception {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    /** 供 MapSurfaceView.getMapSurfaceDpi 调用：返回 0 表示用原版，>0 为覆盖值。 */
    public static int dpiOverride(int screenId) {
        try {
            int v = (screenId == 0) ? EtaConfig.dpiMain : EtaConfig.dpiInst;
            int ret = v > 0 ? v : 0;
            android.util.Log.w("DshEta", "dpiOverride screen=" + screenId
                    + " main=" + EtaConfig.dpiMain + " inst=" + EtaConfig.dpiInst
                    + " ret=" + ret);
            return ret;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 供 base 层 smali 调用：资源 id 名称回退（防止资源重排后硬编码 id 失效）。 */
    public static int idMapSurface(android.content.Context c) {
        return resId(c, "map_surface", 0x7f080128);
    }

    public static int idUiSurface(android.content.Context c) {
        return resId(c, "ui_surface", 0x7f0801f2);
    }

    private static int resId(android.content.Context c, String name, int def) {
        try {
            int id = c.getResources().getIdentifier(name, "id", c.getPackageName());
            return id != 0 ? id : def;
        } catch (Throwable t) {
            return def;
        }
    }

    /** 无悬浮窗权限时尝试跳到系统授权页（车机可能没有该页，异常吞掉）。 */
    public static void tryOverlayPermission(android.content.Context c) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 23
                    && !android.provider.Settings.canDrawOverlays(c)) {
                android.content.Intent i = new android.content.Intent(
                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + c.getPackageName()));
                i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
            }
        } catch (Throwable ignore) {
        }
    }

    private static String formatSapaKm(int m) {
        if (m < 0) {
            return "";
        }
        return String.format(java.util.Locale.US, "%.1f公里", m / 1000f);
    }

    private static String formatDistance(int m) {
        if (m < 0) {
            return "";
        }
        if (m >= 1000) {
            return String.format(java.util.Locale.US, "%.1f公里", m / 1000.0);
        }
        return m + "米";
    }

    /** 调参 App 的控制指令。 */
    private static void onCtrl(Context context, Intent intent) {
        String cmd = safe(intent.getStringExtra(CMD));
        Log.w(TAG, "ctrl: cmd=" + cmd);
        DshLog.w("Ctrl", "cmd=" + cmd);
        if ("lanehooks".equals(cmd)) {
            boolean ok = NativeBridge.tryInstallMainLaneHooks();
            Log.w(TAG, "lanehooks installed=" + ok + " count=" + NativeBridge.mainLaneHooksInstalled()
                    + " state=" + NativeBridge.mainLaneState());
            return;
        }
        if ("hideall".equals(cmd)) {   /* v303：一键隐藏全部组件（不绘制） */
            boolean hide = intent.getIntExtra("on", EtaConfig.overlayOff ? 1 : 0) != 0;
            OverlayControl.apply(context, hide);
            Log.w(TAG, "hideall on=" + hide);
        }
        if ("dbgflag".equals(cmd)) {
            boolean noLane = intent.getIntExtra("nolane", EtaConfig.dbgNoLaneHook ? 1 : 0) != 0;
            boolean noNavi = intent.getIntExtra("nonavi", EtaConfig.dbgNoNaviHook ? 1 : 0) != 0;
            boolean noIcon = intent.getIntExtra("noicon", EtaConfig.dbgNoIconHook ? 1 : 0) != 0;
            EtaConfig.applyDbgFlags(context, noLane, noNavi, noIcon);
            Log.w(TAG, "dbgflag nolane=" + noLane + " nonavi=" + noNavi + " noicon=" + noIcon);
            DshLog.w("Dbg", "flags nolane=" + noLane + " nonavi=" + noNavi
                    + " noicon=" + noIcon + " (restart AMap to take effect)");
        }
        if ("lanetree".equals(cmd)) {
            LaneBarOverlay.dumpLaneTree();
            Log.w(TAG, "lanetree dumped");
        }
        if ("lanestats".equals(cmd)) {
            NativeBridge.logMainLaneStats();
            Log.w(TAG, "lanestats events=" + LaneSignal.eventCount()
                    + " navi=" + LaneSignal.naviVisible()
                    + " cruise=" + LaneSignal.cruiseVisible());
            return;
        }
        if ("lanedump".equals(cmd)) {
            try {
                String path = context.getFilesDir().getAbsolutePath() + "/dsh_lane_data.bin";
                int n = NativeBridge.dumpLaneData(path);
                Log.w(TAG, "lanedump records=" + n + " path=" + path);
            } catch (Throwable t) {
                Log.w(TAG, "lanedump failed", t);
            }
            return;
        }
        if ("viewprobe".equals(cmd)) {
            boolean ok = NativeBridge.installViewProbe();
            NativeBridge.viewProbe();
            Log.w(TAG, "viewprobe installed=" + ok);
            return;
        }
        if ("viewlock".equals(cmd)) {
            int lock = intent.getIntExtra("lock", 1);
            float level = intent.getFloatExtra("level", -1f);
            float pitch = intent.getFloatExtra("pitch", -1f);
            if (level >= 0f) {
                level = Math.max(0f, Math.min(20f, level));
            }
            if (pitch > 0f) {
                pitch = Math.max(1f, Math.min(89f, pitch));
            }
            EtaConfig.viewLock = lock != 0;
            EtaConfig.viewLevel = level;
            EtaConfig.viewPitch = pitch;
            try {
                EtaConfig.save(context);
            } catch (Throwable ignore) {
            }
            NativeBridge.installViewProbe();
            NativeBridge.applyViewLock(EtaConfig.viewLock, level, pitch);
            Log.w(TAG, "viewlock lock=" + lock + " level=" + level + " pitch=" + pitch
                    + " current=" + NativeBridge.viewCurrentLevel());
            return;
        }
        if ("viewstats".equals(cmd)) {
            NativeBridge.logViewStats();
            Log.w(TAG, "viewstats current=" + NativeBridge.viewCurrentLevel());
            return;
        }
        if ("viewdump".equals(cmd)) {
            try {
                String path = context.getFilesDir().getAbsolutePath() + "/dsh_view_vt.bin";
                int n = NativeBridge.dumpViewVtables(path);
                Log.w(TAG, "viewdump n=" + n + " path=" + path);
            } catch (Throwable t) {
                Log.w(TAG, "viewdump failed", t);
            }
            return;
        }
        if ("ovshooks".equals(cmd)) {
            boolean ok = NativeBridge.installOverspeedHooks();
            Log.w(TAG, "ovshooks installed=" + ok);
            return;
        }
        if ("navtest".equals(cmd)) {
            String add = intent.getStringExtra("add");
            String nnAdd = intent.getStringExtra("nnadd");
            NavCardOverlay.update(context, "13米", "鄞州大道", 2,
                    add == null ? "sou2" : add, "随后 82米", "", 66,
                    nnAdd == null ? "sou2" : nnAdd);
            Log.w(TAG, "debug navtest add=" + add + " nnAdd=" + nnAdd);
            return;
        }
        if ("navistart".equals(cmd)) {
            onNaviStartNative();
            Log.w(TAG, "debug navistart");
            return;
        }
        if ("naviend".equals(cmd)) {
            onNaviEndNative();
            Log.w(TAG, "debug naviend");
            return;
        }        if ("logpath".equals(cmd)) {
            Log.w(TAG, "logpath=" + DshLog.path());
            DshLog.w("Ctrl", "logpath=" + DshLog.path());
            return;
        }
        if ("logflush".equals(cmd)) {
            DshLog.flush();
            Log.w(TAG, "log flushed");
            return;
        }
        if ("nativeon".equals(cmd)) {
            EtaConfig.nativeEnhance = intent.getIntExtra("on", 1) != 0;
            try {
                EtaConfig.save(context);
            } catch (Throwable ignore) {
            }
            Log.w(TAG, "nativeon=" + EtaConfig.nativeEnhance + " mode=" + NativeBridge.nativeMode()
                    + "（请重启高德生效）");
            return;
        }
        if ("ovsstats".equals(cmd)) {
            NativeBridge.overspeedStats();
            Log.w(TAG, "ovsstats native=" + NativeBridge.overspeedState()
                    + " full=" + OverspeedSignal.fullScreen()
                    + " type=" + OverspeedSignal.cameraType()
                    + " events=" + OverspeedSignal.eventCount());
            return;
        }
        if ("ovsinject".equals(cmd)) {
            int limit = intent.getIntExtra("limit", 0);
            int road = intent.getIntExtra("road", 0);
            NativeBridge.overspeedInject(limit, road);
            Log.w(TAG, "ovsinject limit=" + limit + " road=" + road);
            return;
        }
        if ("rededge".equals(cmd)) {
            int on = intent.getIntExtra("on", 1);
            int type = intent.getIntExtra("type", 2);
            OverspeedSignal.forceShow(on != 0, type);
            Log.w(TAG, "rededge on=" + on + " type=" + type + " cfg=" + EtaConfig.redEdge);
            return;
        }
        if ("rededgecfg".equals(cmd)) {
            EtaConfig.redEdge = intent.getIntExtra("on", 1) != 0;
            try {
                EtaConfig.save(context);
            } catch (Throwable ignore) {
            }
            if (!EtaConfig.redEdge) {
                OverspeedSignal.forceShow(false, 0);
            }
            Log.w(TAG, "rededgecfg redEdge=" + EtaConfig.redEdge);
            sendState(context);
            return;
        }
        if ("vehaudio".equals(cmd)) {
            int on = intent.getIntExtra("on", EtaConfig.vehAudio ? 1 : 0);
            EtaConfig.vehAudio = on != 0;
            try {
                EtaConfig.save(context);
            } catch (Throwable ignore) {
            }
            Log.w(TAG, "vehaudio=" + EtaConfig.vehAudio);
            DshLog.w("VehAudio", "toggle " + EtaConfig.vehAudio);
            VehAudioBridge.dump();
            return;
        }
        if ("vehaudstats".equals(cmd)) {
            VehAudioBridge.dump();
            return;
        }        if ("asvghook".equals(cmd)) {
            try {
                boolean ok = NativeBridge.installAsvgHook();
                Log.w(TAG, "asvghook installed=" + ok);
            } catch (Throwable t) {
                Log.w(TAG, "asvghook failed", t);
            }
            return;
        }
        if ("svgdump".equals(cmd)) {
            try {
                String dir = context.getFilesDir().getAbsolutePath() + "/dsh_svg";
                java.io.File d = new java.io.File(dir);
                if (!d.exists()) {
                    d.mkdirs();
                }
                NativeBridge.setSvgDumpDir(dir);
                boolean ok = NativeBridge.installAsvgHook();
                Log.w(TAG, "svgdump dir=" + dir + " hook=" + ok);
            } catch (Throwable t) {
                Log.w(TAG, "svgdump failed", t);
            }
            return;
        }
        if ("svgstats".equals(cmd)) {
            Log.w(TAG, "svg dump count: " + NativeBridge.svgDumpCount());
            return;
        }
        if ("svgrender".equals(cmd)) {
            try {
                String base = context.getFilesDir().getAbsolutePath();
                int n = NativeBridge.renderSvgAll(base + "/dsh_svg", base + "/dsh_bmp");
                Log.w(TAG, "svgrender rendered=" + n);
            } catch (Throwable t) {
                Log.w(TAG, "svgrender failed", t);
            }
            return;
        }
        if ("asvgstats".equals(cmd)) {
            Log.w(TAG, "asvg hook stats: " + NativeBridge.asvgHookStats());
            return;
        }
        if ("convhook".equals(cmd)) {
            try {
                String path = context.getFilesDir().getAbsolutePath()
                        + "/dsh_sapa_convert.bin";
                boolean ok = NativeBridge.installConvertHook(path);
                Log.w(TAG, "convhook installed=" + ok + " dump=" + path);
            } catch (Throwable t) {
                Log.w(TAG, "convhook failed", t);
            }
            return;
        }
        if ("fillhook".equals(cmd)) {
            try {
                boolean ok = NativeBridge.installFillHook();
                Log.w(TAG, "fillhook installed=" + ok);
            } catch (Throwable t) {
                Log.w(TAG, "fillhook failed", t);
            }
            return;
        }
        if ("dumpfill".equals(cmd)) {
            String path = context.getFilesDir().getAbsolutePath() + "/dsh_fill.bin";
            int n = NativeBridge.dumpFill(path);
            Log.w(TAG, "dumpfill records=" + n + " path=" + path);
            return;
        }
        if ("fillstats".equals(cmd)) {
            Log.w(TAG, "fill hook count: " + NativeBridge.fillHookCount());
            return;
        }
        if ("facstats".equals(cmd)) {
            Log.w(TAG, "facility hook stats: " + NativeBridge.facilityTypeHookStats());
            return;
        }
        if ("convstats".equals(cmd)) {
            Log.w(TAG, "convert hook stats: " + NativeBridge.convertHookStats());
            return;
        }
        if ("safescan16".equals(cmd)) {
            try {
                String name = intent.getStringExtra("name");
                if (name == null || name.length() == 0) {
                    name = lastSapaName;
                }
                if (name == null || name.length() == 0) {
                    Log.w(TAG, "safescan16: no name");
                    return;
                }
                String path = context.getFilesDir().getAbsolutePath() + "/dsh_scan16.bin";
                int hits = NativeBridge.safeScan16(name, path, 2048, 30);
                Log.w(TAG, "safescan16 name=" + name + " hits=" + hits + " path=" + path);
            } catch (Throwable t) {
                Log.w(TAG, "safescan16 failed", t);
            }
            return;
        }
        if ("safescan".equals(cmd)) {
            try {
                String name = intent.getStringExtra("name");
                if (name == null || name.length() == 0) {
                    name = lastSapaName;
                }
                if (name == null || name.length() == 0) {
                    Log.w(TAG, "safescan: no name");
                    return;
                }
                String path = context.getFilesDir().getAbsolutePath() + "/dsh_safe_scan.bin";
                int hits = NativeBridge.safeScan(name, path, 4096, 20);
                Log.w(TAG, "safescan name=" + name + " hits=" + hits + " path=" + path);
            } catch (Throwable t) {
                Log.w(TAG, "safescan failed", t);
            }
            return;
        }
        if ("fachook".equals(cmd)) {
            boolean ok = NativeBridge.installFacilityHooks();
            Log.w(TAG, "fachook installed=" + ok);
            return;
        }
        if ("facstats".equals(cmd)) {
            Log.w(TAG, "facility hook calls: " + NativeBridge.facilityHookCalls());
            return;
        }
        if ("sapahook".equals(cmd)) {
            try {
                String path = context.getFilesDir().getAbsolutePath()
                        + "/dsh_sapa_dump.bin";
                boolean ok = NativeBridge.installSapaHook(path);
                Log.w(TAG, "sapahook installed=" + ok + " dump=" + path);
            } catch (Throwable t) {
                Log.w(TAG, "sapahook failed", t);
            }
            return;
        }
        if ("sapascan".equals(cmd)) {
            try {
                String name = intent.getStringExtra("name");
                if (name == null || name.length() == 0) {
                    name = lastSapaName;
                }
                if (name == null || name.length() == 0) {
                    Log.w(TAG, "sapascan: no service area name known");
                    return;
                }
                String path = context.getFilesDir().getAbsolutePath()
                        + "/dsh_sapa_scan.bin";
                int radius = intent.getIntExtra("radius", 640);
                int maxHits = intent.getIntExtra("hits", 40);
                int hits = NativeBridge.scanProcessMemory(name, path, radius, maxHits);
                Log.w(TAG, "sapascan name=" + name + " hits=" + hits + " path=" + path);
            } catch (Throwable t) {
                Log.w(TAG, "sapascan failed", t);
            }
            return;
        }
        if ("sapastats".equals(cmd)) {
            Log.w(TAG, "sapa hook stats: " + NativeBridge.sapaHookStats());
            return;
        }
        if ("testfac".equals(cmd)) {
            ServiceAreaOverlay.update(context, "慈城服务区", "12公里", "慈溪服务区", "40公里",
                    new int[]{0, 1, 2, 3}, null);
            Log.w(TAG, "testfac with icons");
            return;
        }
        if ("testsapa".equals(cmd)) {
            ServiceAreaOverlay.update(context,
                    intent.getStringExtra("n1"), intent.getStringExtra("d1"),
                    intent.getStringExtra("n2"), intent.getStringExtra("d2"));
            Log.w(TAG, "testsapa n1=" + intent.getStringExtra("n1")
                    + " d1=" + intent.getStringExtra("d1"));
            return;
        }
        if ("testlim".equals(cmd)) {
            int sp = intent.getIntExtra("speed", 0);
            String rd = intent.getStringExtra("road");
            SpeedLimitOverlay.update(sp, rd);
            Log.w(TAG, "testlim speed=" + sp + " road=" + rd);
            return;
        }
        /* ---- 视野实验入口：直接调用高德进程内的协议 JNI ---- */
        if ("op".equals(cmd)) {
            try {
                int a = intent.getIntExtra("a", 0);
                int b = intent.getIntExtra("b", 0);
                int c = intent.getIntExtra("c", 0);
                Class<?> cls = Class.forName("com.autonavi.amapauto.jni.protocol.AndroidProtocolExe");
                java.lang.reflect.Method m = cls.getMethod("doOperaMap",
                        int.class, int.class, int.class, int.class);
                m.invoke(null, 0, a, b, c);
                Log.w(TAG, "op a=" + a + " b=" + b + " c=" + c);
            } catch (Throwable t) {
                Log.w(TAG, "op failed", t);
            }
            return;
        }
        if ("zt".equals(cmd)) {
            try {
                int a = intent.getIntExtra("a", 0);
                int b = intent.getIntExtra("b", 0);
                Class<?> cls = Class.forName("com.autonavi.amapauto.jni.protocol.AndroidProtocolExe");
                java.lang.reflect.Method m = cls.getMethod("nativeZoomMapTimes",
                        int.class, int.class, int.class);
                m.invoke(null, 0, a, b);
                Log.w(TAG, "zt a=" + a + " b=" + b);
            } catch (Throwable t) {
                Log.w(TAG, "zt failed", t);
            }
            return;
        }
        if ("ext".equals(cmd)) {
            try {
                int w = intent.getIntExtra("w", 1001);
                int l = intent.getIntExtra("l", 15);
                int mo = intent.getIntExtra("m", 0);
                int p = intent.getIntExtra("p", 1);
                Class<?> cls = Class.forName("com.autonavi.amapauto.jni.protocol.AndroidProtocolExe");
                java.lang.reflect.Method m = cls.getMethod("setExternalScreenMapStatus",
                        int.class, int.class, int.class, int.class);
                m.invoke(null, w, l, mo, p);
                Log.w(TAG, "ext w=" + w + " l=" + l + " m=" + mo + " p=" + p);
            } catch (Throwable t) {
                Log.w(TAG, "ext failed", t);
            }
            return;
        }
        if ("lock".equals(cmd)) {
            try {
                boolean on = intent.getBooleanExtra("on", true);
                Class<?> cls = Class.forName("com.autonavi.amapauto.jni.protocol.AndroidProtocolExe");
                java.lang.reflect.Method m = cls.getMethod("setExternalScreenDynamicLevelLock",
                        int.class, boolean.class);
                m.invoke(null, 1001, on);
                Log.w(TAG, "lock on=" + on);
            } catch (Throwable t) {
                Log.w(TAG, "lock failed", t);
            }
            return;
        }
        if ("laneflag".equals(cmd)) {
            int v = intent.getIntExtra("navi", -1);
            LaneBarOverlay.setNaviOverride(v);
            Log.w(TAG, "laneflag navi=" + v);
            return;
        }
        if ("views".equals(cmd)) {
            int inst = intent.getIntExtra("inst", EtaConfig.lvInst);
            EtaConfig.applyViews(context, inst, EtaConfig.lvMain);
            applyClusterView();
            Log.w(TAG, "views inst=" + EtaConfig.lvInst + " lock=" + EtaConfig.instLock);
            sendState(context);
            return;
        }
        if ("instlock".equals(cmd)) {
            int lock = intent.getIntExtra("lock", 1);
            int level = intent.getIntExtra("level", EtaConfig.lvInst);
            float pitch = intent.getFloatExtra("pitch", EtaConfig.instPitch);
            EtaConfig.instLock = lock != 0;
            EtaConfig.lvInst = Math.max(0, Math.min(20, level));
            EtaConfig.instPitch = pitch;
            try {
                EtaConfig.save(context);
            } catch (Throwable ignore) {
            }
            applyInstLockConfig();
            Log.w(TAG, "instlock lock=" + EtaConfig.instLock + " level=" + EtaConfig.lvInst
                    + " pitch=" + EtaConfig.instPitch);
            sendState(context);
            return;
        }
        if ("funcset".equals(cmd)) {
            String key = intent.getStringExtra("key");
            String value = intent.getStringExtra("value");
            if (key != null && key.length() > 0 && value != null) {
                try {
                    Class<?> tc = Class.forName("com.autonavi.amapauto.framework.TurboConfig");
                    java.lang.reflect.Method instM = tc.getMethod("c");
                    Object inst = instM.invoke(null);
                    try {
                        java.lang.reflect.Method mSet = tc.getMethod("m", boolean.class);
                        mSet.invoke(inst, true);
                    } catch (Throwable ignore) {
                    }
                    java.lang.reflect.Method setM = tc.getMethod("p", String.class, String.class);
                    Object ok = setM.invoke(inst, key, value);
                    String back = null;
                    try {
                        java.lang.reflect.Method getM = tc.getMethod("i", String.class);
                        back = String.valueOf(getM.invoke(inst, key));
                    } catch (Throwable ignore) {
                    }
                    Log.w(TAG, "funcset key=" + key + " value=" + value + " ok=" + ok
                            + " readback=" + back);
                } catch (Throwable t) {
                    Log.w(TAG, "funcset failed", t);
                }
            }
            return;
        }
        if ("daynight".equals(cmd)) {
            boolean lf = intent.getBooleanExtra("lampFollow", EtaConfig.dnLamp);
            boolean fn = intent.getBooleanExtra("forceNight", EtaConfig.dnForce);
            int ns = intent.getIntExtra("nightStart", EtaConfig.dnStart);
            int ne = intent.getIntExtra("nightEnd", EtaConfig.dnEnd);
            EtaConfig.applyDayNight(context, lf, fn, ns, ne);
            startLampService();
            sendLampCfg();
            Log.w(TAG, "daynight cfg lamp=" + lf + " force=" + fn + " " + ns + "-" + ne);
            sendState(context);
            return;
        }
        if (CMD_APPLY.equals(cmd)) {
            int x = intent.getIntExtra(EX_X, EtaConfig.x);
            int y = intent.getIntExtra(EX_Y, EtaConfig.y);
            float scale = intent.getFloatExtra(EX_SCALE, EtaConfig.scale);
            int nX = intent.getIntExtra(EX_NAV_X, EtaConfig.navX);
            int nY = intent.getIntExtra(EX_NAV_Y, EtaConfig.navY);
            float nScale = intent.getFloatExtra(EX_NAV_SCALE, EtaConfig.navScale);
            int eA = intent.getIntExtra(EX_ALPHA, EtaConfig.alpha);
            int eFg = intent.getIntExtra(EX_FG, EtaConfig.fgColor);
            int eBg = intent.getIntExtra(EX_BG, EtaConfig.bgColor);
            int nA = intent.getIntExtra(EX_NAV_ALPHA, EtaConfig.navAlpha);
            int nFg = intent.getIntExtra(EX_NAV_FG, EtaConfig.navFgColor);
            int nBg = intent.getIntExtra(EX_NAV_BG, EtaConfig.navBgColor);
            EtaConfig.applyRemote(context, x, y, scale, eA, eFg, eBg,
                    nX, nY, nScale, nA, nFg, nBg);
            EtaConfig.save(context);
            EtaOverlay.applyConfig();
            NavCardOverlay.applyConfig();
            int lx = intent.getIntExtra(EX_LIM_X, EtaConfig.limX);
            int ly = intent.getIntExtra(EX_LIM_Y, EtaConfig.limY);
            float lsc = intent.getFloatExtra(EX_LIM_SCALE, EtaConfig.limScale);
            int lA = intent.getIntExtra(EX_LIM_ALPHA, EtaConfig.limAlpha);
            int lFg = intent.getIntExtra(EX_LIM_FG, EtaConfig.limFgColor);
            int lBg = intent.getIntExtra(EX_LIM_BG, EtaConfig.limBgColor);
            EtaConfig.applyLim(context, lx, ly, lsc, lA, lFg, lBg);
            int sx = intent.getIntExtra(EX_SRV_X, EtaConfig.srvX);
            int sy = intent.getIntExtra(EX_SRV_Y, EtaConfig.srvY);
            float ssc = intent.getFloatExtra(EX_SRV_SCALE, EtaConfig.srvScale);
            int sFg = intent.getIntExtra(EX_SRV_FG, EtaConfig.srvFg);
            int sBg = intent.getIntExtra(EX_SRV_BG, EtaConfig.srvBg);
            int sA = intent.getIntExtra(EX_SRV_ALPHA, EtaConfig.srvAlpha);
            boolean sShow = intent.getBooleanExtra(EX_SRV_SHOW, EtaConfig.srvShow);
            EtaConfig.applySrv(context, sx, sy, ssc, sFg, sBg, sA, sShow);
            boolean eShow = intent.getBooleanExtra(EX_ETA_SHOW, EtaConfig.etaShow);
            boolean nShow = intent.getBooleanExtra(EX_NAV_SHOW, EtaConfig.navShow);
            EtaConfig.setShow(context, eShow, nShow);
            boolean lShow = intent.getBooleanExtra(EX_LIM_SHOW, EtaConfig.limShow);
            int dMain = intent.getIntExtra(EX_DPI_MAIN, EtaConfig.dpiMain);
            int dInst = intent.getIntExtra(EX_DPI_INST, EtaConfig.dpiInst);
            EtaConfig.applyDpi(context, dMain, dInst);
            int mScale = intent.getIntExtra(EX_MAP_SCALE, -100);
            if (mScale != -100) {
                EtaConfig.applyMapScale(context, mScale);
                writeScaleFile(EtaConfig.mapScale);
                loadNativeForReal();
                /* postScreenRefresh(context); 先禁用，验证只 reinit 是否安全 */
            }
            EtaConfig.setLimShow(context, lShow);
            boolean laneShow = intent.getBooleanExtra(EX_LANE_SHOW, EtaConfig.laneShow);
            int laneX = intent.getIntExtra(EX_LANE_X, EtaConfig.laneX);
            int laneY = intent.getIntExtra(EX_LANE_Y, EtaConfig.laneY);
            float laneSc = intent.getFloatExtra(EX_LANE_SCALE, EtaConfig.laneScale);
            int laneA = intent.getIntExtra(EX_LANE_ALPHA, EtaConfig.laneAlpha);
            int laneBg = intent.getIntExtra(EX_LANE_BG, EtaConfig.laneBg);
            int laneFg = intent.getIntExtra(EX_LANE_FG, EtaConfig.laneFg);
            EtaConfig.applyLane(context, laneShow, laneX, laneY, laneSc, laneA, laneBg, laneFg);
            /* v310：全程路况条 */
            /* v311：只有本次广播确实带了 tmc 字段才覆盖，避免其它组件“恢复默认/应用”把路况条参数写坏 */
            boolean tmcShow = intent.hasExtra("tmcShow")
                    ? intent.getBooleanExtra("tmcShow", EtaConfig.tmcShow) : EtaConfig.tmcShow;
            int tmcX = intent.hasExtra("tmcX")
                    ? intent.getIntExtra("tmcX", EtaConfig.tmcX) : EtaConfig.tmcX;
            int tmcY = intent.hasExtra("tmcY")
                    ? intent.getIntExtra("tmcY", EtaConfig.tmcY) : EtaConfig.tmcY;
            int tmcW = intent.hasExtra("tmcW")
                    ? intent.getIntExtra("tmcW", EtaConfig.tmcW) : EtaConfig.tmcW;
            int tmcH = intent.hasExtra("tmcH")
                    ? intent.getIntExtra("tmcH", EtaConfig.tmcH) : EtaConfig.tmcH;
            int tmcMarkBg = intent.hasExtra("tmcMarkBg")
                    ? intent.getIntExtra("tmcMarkBg", EtaConfig.tmcMarkBg) : EtaConfig.tmcMarkBg;
            int tmcMarkFg = intent.hasExtra("tmcMarkFg")
                    ? intent.getIntExtra("tmcMarkFg", EtaConfig.tmcMarkFg) : EtaConfig.tmcMarkFg;
            EtaConfig.applyTmc(context, tmcShow, tmcX, tmcY, tmcW, tmcH, tmcMarkBg, tmcMarkFg);
            RouteTrafficBarOverlay.applyConfig();
            LaneBarOverlay.applyConfig();
            SpeedLimitOverlay.applyConfig();
            EtaOverlay.applyConfig();
            NavCardOverlay.applyConfig();
            ServiceAreaOverlay.applyConfig();
            SpeedLimitOverlay.applyConfig();
        } else if (CMD_RESET.equals(cmd)) {
            EtaConfig.resetToDefault(context);
            EtaOverlay.applyConfig();
            NavCardOverlay.applyConfig();
            SpeedLimitOverlay.applyConfig();
            ServiceAreaOverlay.applyConfig();
            LaneBarOverlay.applyConfig();
        }
        if ("restart".equals(cmd)) {
            requestRestart(context);
            return;
        }

        if (CMD_APPLY.equals(cmd) || CMD_RESET.equals(cmd) || CMD_QUERY.equals(cmd)) {
            sendState(context);
        }
        if (CMD_APPLY.equals(cmd) && intent.getBooleanExtra(EX_RESTART, false)
                && restartScheduled.compareAndSet(false, true)) {
            requestRestart(context);
        }
    }

    private static void sendState(Context context) {
        try {
            Intent i = new Intent(STATE_ACTION);
            i.setPackage("com.dsheta.tuner");
            i.putExtra(EX_X, EtaConfig.x);
            i.putExtra(EX_Y, EtaConfig.y);
            i.putExtra(EX_SCALE, EtaConfig.scale);
            i.putExtra(EX_NAV_X, EtaConfig.navX);
            i.putExtra(EX_NAV_Y, EtaConfig.navY);
            i.putExtra(EX_NAV_SCALE, EtaConfig.navScale);
            i.putExtra(EX_ALPHA, EtaConfig.alpha);
            i.putExtra(EX_FG, EtaConfig.fgColor);
            i.putExtra(EX_BG, EtaConfig.bgColor);
            i.putExtra(EX_NAV_ALPHA, EtaConfig.navAlpha);
            i.putExtra(EX_NAV_FG, EtaConfig.navFgColor);
            i.putExtra(EX_NAV_BG, EtaConfig.navBgColor);
            i.putExtra(EX_LIM_X, EtaConfig.limX);
            i.putExtra(EX_LIM_Y, EtaConfig.limY);
            i.putExtra(EX_LIM_SCALE, EtaConfig.limScale);
            i.putExtra(EX_LIM_ALPHA, EtaConfig.limAlpha);
            i.putExtra(EX_LIM_FG, EtaConfig.limFgColor);
            i.putExtra(EX_LIM_BG, EtaConfig.limBgColor);
            i.putExtra(EX_SRV_X, EtaConfig.srvX);
            i.putExtra(EX_SRV_Y, EtaConfig.srvY);
            i.putExtra(EX_SRV_SCALE, EtaConfig.srvScale);
            i.putExtra(EX_SRV_FG, EtaConfig.srvFg);
            i.putExtra(EX_SRV_BG, EtaConfig.srvBg);
            i.putExtra(EX_SRV_ALPHA, EtaConfig.srvAlpha);
            i.putExtra(EX_SRV_SHOW, EtaConfig.srvShow);
            i.putExtra(EX_ETA_SHOW, EtaConfig.etaShow);
            i.putExtra(EX_NAV_SHOW, EtaConfig.navShow);
            i.putExtra("inst", EtaConfig.lvInst);
            i.putExtra("instLock", EtaConfig.instLock);
            i.putExtra("instPitch", EtaConfig.instPitch);
            i.putExtra("main", EtaConfig.lvMain);
            i.putExtra(EX_LANE_SHOW, EtaConfig.laneShow);
            i.putExtra(EX_LANE_X, EtaConfig.laneX);
            i.putExtra(EX_LANE_Y, EtaConfig.laneY);
            i.putExtra(EX_LANE_SCALE, EtaConfig.laneScale);
            i.putExtra(EX_LANE_ALPHA, EtaConfig.laneAlpha);
            i.putExtra(EX_LANE_BG, EtaConfig.laneBg);
            i.putExtra(EX_LANE_FG, EtaConfig.laneFg);
            i.putExtra("tmcShow", EtaConfig.tmcShow);
            i.putExtra("tmcX", EtaConfig.tmcX);
            i.putExtra("tmcY", EtaConfig.tmcY);
            i.putExtra("tmcW", EtaConfig.tmcW);
            i.putExtra("tmcH", EtaConfig.tmcH);
            i.putExtra("tmcMarkBg", EtaConfig.tmcMarkBg);
            i.putExtra("tmcMarkFg", EtaConfig.tmcMarkFg);
            i.putExtra("dbgNoLane", EtaConfig.dbgNoLaneHook);
            i.putExtra("dbgNoNavi", EtaConfig.dbgNoNaviHook);
            i.putExtra("dbgNoIcon", EtaConfig.dbgNoIconHook);
            i.putExtra("overlayOff", EtaConfig.overlayOff);
            i.putExtra("lampFollow", EtaConfig.dnLamp);
            i.putExtra("forceNight", EtaConfig.dnForce);
            i.putExtra("nightStart", EtaConfig.dnStart);
            i.putExtra("nightEnd", EtaConfig.dnEnd);
            i.putExtra("viewLock", EtaConfig.viewLock);
            i.putExtra("viewLevel", EtaConfig.viewLevel);
            i.putExtra("viewPitch", EtaConfig.viewPitch);
            try {
                i.putExtra("viewNow", NativeBridge.viewCurrentLevel());
            i.putExtra("redEdge", EtaConfig.redEdge);
            } catch (Throwable ignore) {
            }
            context.sendBroadcast(i);
            Log.w(TAG, "state sent eta(" + EtaConfig.x + "," + EtaConfig.y + ","
                    + EtaConfig.scale + ") nav(" + EtaConfig.navX + "," + EtaConfig.navY
                    + "," + EtaConfig.navScale + ")");
        } catch (Throwable t) {
            Log.w(TAG, "sendState failed", t);
        }
    }

    private static boolean isNavigating(int type, int remainDis, String etaText) {
        // TYPE=0 普通导航；TYPE=1 模拟导航（同样有导航数据）；TYPE=2 已退出/巡航
        if (type != 0 && type != 1) {
            return false;
        }
        return remainDis > 0 || etaText.length() > 0;
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }

    // --- 无用但必须实现的 ContentProvider 接口 ---
    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
