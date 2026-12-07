package com.dsheta;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

/**
 * 仪表卡片配置（持久化在高德进程 SharedPreferences 文件 dsh_eta_cfg.xml）。
 *
 * 每个组件包含：位置(x,y)、缩放(scale)、透明度(alpha 0-255)、
 * 前景色(fg，文字/图标)、背景色(bg，卡片底色)。
 */
final class EtaConfig {

    private static final String TAG = "DshEta";
    static final String PREFS = "dsh_eta_cfg";

    // ETA 卡默认（2026-12-02 按用户调参结果固化）
    static final int DEF_X = 1406;
    static final int DEF_Y = 560;
    static final float DEF_SCALE = 1f;
    static final int DEF_ALPHA = 255;
    static final int DEF_FG = 0xFFFFFFFF;
    static final int DEF_BG = 0xFF3E3E3E;

    // 导航卡默认
    static final int DEF_NAV_X = 486;
    static final int DEF_NAV_Y = 165;
    static final float DEF_NAV_SCALE = 1f;
    static final int DEF_NAV_ALPHA = 255;
    static final int DEF_NAV_FG = 0xFFFFFFFF;
    static final int DEF_NAV_BG = 0xFF040406;

    // 限速道路卡默认（2026-12-02 按用户调参结果固化）
    static final int DEF_LIM_X = 960;
    static final int DEF_LIM_Y = 600;
    static final float DEF_LIM_SCALE = 1f;
    // 服务区卡默认（2026-12-02 按用户调参结果固化，位置为左上角）
    static final int DEF_SRV_X = 460;
    static final int DEF_SRV_Y = 370;
    static final float DEF_SRV_SCALE = 1f;

    // 车道条（副屏，自绘高德原生车道面板 View）
    static final int DEF_LANE_X = 900;
    static final int DEF_LANE_Y = 97;
    static final float DEF_LANE_SCALE = 1f;
    static final int DEF_LANE_ALPHA = 255;
    static final int DEF_LANE_BG = 0;   /* 0=沿用默认蓝底（自绘） */
    static final int DEF_LANE_FG = 0xFFFFFFFF;   /* 箭头前景色（自绘） */
    /* v310：全程路况条（自绘，默认仪表左侧垂直居中；宽高=主屏实测 24x452） */
    static final boolean DEF_TMC_ON = true;
    static final int DEF_TMC_X = 48;
    static final int DEF_TMC_Y = 79;   /* (610-452)/2 = 79，左侧垂直居中 */
    static final int DEF_TMC_W = 24;
    static final int DEF_TMC_H = 452;
    static final int DEF_TMC_MARK_BG = 0xFFFFFFFF;
    static final int DEF_TMC_MARK_FG = 0xFF2B70FF;

    // 日夜模式（2026-12-02 按用户调参结果固化：强制夜间 14:30-08:00）
    static final int DEF_NIGHT_START = 870;   /* 14:30 */
    static final int DEF_NIGHT_END = 480;     /* 08:00 */


    static volatile int x = DEF_X;
    static volatile int y = DEF_Y;
    static volatile float scale = DEF_SCALE;
    static volatile int alpha = DEF_ALPHA;
    static volatile int fgColor = DEF_FG;
    static volatile int bgColor = DEF_BG;

    static volatile int navX = DEF_NAV_X;
    static volatile int navY = DEF_NAV_Y;
    static volatile float navScale = DEF_NAV_SCALE;
    static volatile int navAlpha = DEF_NAV_ALPHA;
    static volatile int navFgColor = DEF_NAV_FG;
    static volatile int navBgColor = DEF_NAV_BG;

    static volatile int limX = DEF_LIM_X;
    static volatile int limY = DEF_LIM_Y;
    static volatile float limScale = DEF_LIM_SCALE;
    static volatile int limAlpha = 255;
    static volatile int limFgColor = 0xFFFFFFFF;
    static volatile int limBgColor = 0xFF000000;
    static volatile int srvX = DEF_SRV_X;
    static volatile int srvY = DEF_SRV_Y;
    static volatile float srvScale = DEF_SRV_SCALE;
    static volatile int srvFg = 0xFFFFFFFF;
    static volatile int srvBg = 0xFF14684A;
    static volatile int srvAlpha = 255;
    static volatile boolean etaShow = true;
    static volatile boolean limShow = true;
    static volatile int dpiMain = 0;   /* 0=原版 */
    static volatile int dpiInst = 0;
    static volatile int mapScale = 15;   /* 视野级别 5~20（旧，保留兼容） */
    static volatile int lvInst = 15;      /* 仪表视野级别 0~17（17=最近） */
    static volatile int lvMain = 15;      /* 中控视野级别 0~17（17=最近） */
    static volatile boolean laneShow = true;
    static volatile int laneX = DEF_LANE_X;
    static volatile int laneY = DEF_LANE_Y;
    static volatile float laneScale = DEF_LANE_SCALE;
    static volatile int laneAlpha = DEF_LANE_ALPHA;
    static volatile int laneBg = DEF_LANE_BG;
    static volatile int laneFg = DEF_LANE_FG;
    static volatile boolean tmcShow = DEF_TMC_ON;
    static volatile int tmcX = DEF_TMC_X;
    static volatile int tmcY = DEF_TMC_Y;
    static volatile int tmcW = DEF_TMC_W;
    static volatile int tmcH = DEF_TMC_H;
    static volatile int tmcMarkBg = DEF_TMC_MARK_BG;
    static volatile int tmcMarkFg = DEF_TMC_MARK_FG;
    static volatile boolean dnLamp = true;   /* v263：默认开启（跟随车辆大灯） */
    static volatile boolean dnForce = true;
    static volatile int dnStart = DEF_NIGHT_START;
    static volatile int dnEnd = DEF_NIGHT_END;
    static volatile boolean navShow = true;
    static volatile boolean srvShow = true;
    /* 第二轮：主屏视野锁定（固定比例尺 / 俯仰角） */
    static volatile boolean viewLock = false;
    static volatile float viewLevel = -1f;   /* <0 = 不强制 */
    static volatile float viewPitch = -1f;   /* <0 = 不强制 */
    /* 第三轮：副屏（仪表）视野锁定 */
    static volatile boolean instLock = false;
    static volatile float instPitch = -1f;   /* <0 = 不强制（尚未验证可用时不用） */
    /* 超速红边呼吸光（副屏镜像） */
    static volatile boolean redEdge = true;
    static volatile boolean vehAudio = true;   /* v271：车机导航音源桥（方案A实验） */
    /* 模拟器(houdini)下默认关闭 native 钩子；真车 ARM 自动启用。真车/模拟器可手动打开 */
    static volatile boolean nativeEnhance = false;
    /* v303：一键隐藏全部组件（不绘制，直接 detach 悬浮窗；投屏/巡航时省资源） */
    static volatile boolean overlayOff = false;
    /* v299 诊断：临时关闭某些 native 钩子（改后重启高德生效） */
    static volatile boolean dbgNoLaneHook = false;
    static volatile boolean dbgNoNaviHook = false;
    static volatile boolean dbgNoIconHook = false;


    private static volatile boolean loaded = false;

    private EtaConfig() {
    }

    static synchronized void load(Context c) {
        if (loaded || c == null) {
            return;
        }
        try {
            SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            x = sp.getInt("etaX", DEF_X);
            y = sp.getInt("etaY", DEF_Y);
            scale = sp.getFloat("etaScale", DEF_SCALE);
            alpha = sp.getInt("etaAlpha", DEF_ALPHA);
            fgColor = sp.getInt("etaFg", DEF_FG);
            bgColor = sp.getInt("etaBg", DEF_BG);
            navX = sp.getInt("navX", DEF_NAV_X);
            navY = sp.getInt("navY", DEF_NAV_Y);
            navScale = sp.getFloat("navScale", DEF_NAV_SCALE);
            navAlpha = sp.getInt("navAlpha", DEF_NAV_ALPHA);
            navFgColor = sp.getInt("navFg", DEF_NAV_FG);
            navBgColor = sp.getInt("navBg", DEF_NAV_BG);
            limX = sp.getInt("limX", DEF_LIM_X);
            limY = sp.getInt("limY", DEF_LIM_Y);
            limScale = sp.getFloat("limScale", DEF_LIM_SCALE);
            limAlpha = sp.getInt("limAlpha", 255);
            limFgColor = sp.getInt("limFg", 0xFFFFFFFF);
            limBgColor = sp.getInt("limBg", 0xFF000000);
            if (limBgColor == 0xFF0C0C10 || limBgColor == 0xE61A1A1E) {
                limBgColor = 0xFF000000;   /* 旧默认迁移成纯黑不透明 */
            }
            srvX = sp.getInt("srvX", DEF_SRV_X);
            srvY = sp.getInt("srvY", DEF_SRV_Y);
            srvScale = sp.getFloat("srvScale", DEF_SRV_SCALE);
        srvFg = sp.getInt("srvFg", 0xFFFFFFFF);
        srvBg = sp.getInt("srvBg", 0xFF14684A);
        srvAlpha = sp.getInt("srvAlpha", 255);
        srvShow = sp.getBoolean("srvShow", true);
        etaShow = sp.getBoolean("etaShow", true);
        limShow = sp.getBoolean("limShow", true);
        dpiMain = sp.getInt("dpiMain", 0);
        dpiInst = sp.getInt("dpiInst", 0);
        mapScale = sp.getInt("mapScale", 15);
        lvInst = Math.min(20, sp.getInt("lvInst", 15));
        lvMain = sp.getInt("lvMain", 15);
        laneShow = sp.getBoolean("laneShow", true);
        laneX = sp.getInt("laneX", DEF_LANE_X);
        laneY = sp.getInt("laneY", DEF_LANE_Y);
        laneScale = sp.getFloat("laneScale", DEF_LANE_SCALE);
        laneAlpha = sp.getInt("laneAlpha", DEF_LANE_ALPHA);
        laneBg = sp.getInt("laneBg", DEF_LANE_BG);
        laneFg = sp.getInt("laneFg", DEF_LANE_FG);
        tmcShow = sp.getBoolean("tmcShow", DEF_TMC_ON);
        tmcX = clampInt(sp.getInt("tmcX", DEF_TMC_X), 0, 1920);
        tmcY = clampInt(sp.getInt("tmcY", DEF_TMC_Y), 0, 720);
        int _tw = sp.getInt("tmcW", DEF_TMC_W);
        int _th = sp.getInt("tmcH", DEF_TMC_H);
        /* 自愈：旧版本/异常广播可能把 W/H 写成 0 或极小值，导致路况条看不见 */
        tmcW = (_tw < 8 || _tw > 200) ? DEF_TMC_W : _tw;
        tmcH = (_th < 80 || _th > 610) ? DEF_TMC_H : _th;
        int _mb = sp.getInt("tmcMarkBg", DEF_TMC_MARK_BG);
        int _mf = sp.getInt("tmcMarkFg", DEF_TMC_MARK_FG);
        tmcMarkBg = (_mb >>> 24) == 0 ? DEF_TMC_MARK_BG : _mb;
        tmcMarkFg = (_mf >>> 24) == 0 ? DEF_TMC_MARK_FG : _mf;
        dnLamp = sp.getBoolean("dnLamp", true);
        dnForce = sp.getBoolean("dnForce", true);
        dnStart = sp.getInt("dnStart", DEF_NIGHT_START);
        dnEnd = sp.getInt("dnEnd", DEF_NIGHT_END);
        navShow = sp.getBoolean("navShow", true);
        viewLock = sp.getBoolean("viewLock", false);
        viewLevel = Math.min(20f, sp.getFloat("viewLevel", -1f));
        viewPitch = sp.getFloat("viewPitch", -1f);
        instLock = sp.getBoolean("instLock", false);
        instPitch = Math.min(89f, sp.getFloat("instPitch", -1f));
        redEdge = sp.getBoolean("redEdge", true);
        vehAudio = sp.getBoolean("vehAudio", true);
        nativeEnhance = sp.getBoolean("nativeEnhance", false);
        overlayOff = sp.getBoolean("overlayOff", false);
        dbgNoLaneHook = sp.getBoolean("dbgNoLaneHook", false);
        dbgNoNaviHook = sp.getBoolean("dbgNoNaviHook", false);
        dbgNoIconHook = sp.getBoolean("dbgNoIconHook", false);
            /* v263：默认值迁移——副屏超速红边、日夜跟随大灯 默认开启（仅迁移一次） */
            try {
                if (!sp.getBoolean("defaultsV2", false)) {
                    dnLamp = true;
                    redEdge = true;
                    sp.edit().putBoolean("dnLamp", true).putBoolean("redEdge", true)
                            .putBoolean("defaultsV2", true).commit();
                    Log.w(TAG, "config migrate: dnLamp=true redEdge=true");
                }
            } catch (Throwable ignore) {
            }            loaded = true;
            Log.w(TAG, "config loaded eta(" + x + "," + y + "," + scale + ",a" + alpha
                    + ",fg" + Integer.toHexString(fgColor) + ",bg" + Integer.toHexString(bgColor)
                    + ") nav(" + navX + "," + navY + "," + navScale + ",a" + navAlpha
                    + ",fg" + Integer.toHexString(navFgColor) + ",bg"
                    + Integer.toHexString(navBgColor) + ")");
        } catch (Throwable t) {
            Log.w(TAG, "config load failed", t);
        }
    }

    static synchronized void save(Context c) {
        if (c == null) {
            return;
        }
        try {
            SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            sp.edit()
                    .putInt("etaX", x).putInt("etaY", y).putFloat("etaScale", scale)
                    .putInt("etaAlpha", alpha).putInt("etaFg", fgColor).putInt("etaBg", bgColor)
                    .putInt("navX", navX).putInt("navY", navY).putFloat("navScale", navScale)
                    .putInt("navAlpha", navAlpha).putInt("navFg", navFgColor)
                    .putInt("navBg", navBgColor)
                    .putInt("limX", limX).putInt("limY", limY)
                    .putFloat("limScale", limScale)
                    .putInt("limAlpha", limAlpha)
                    .putInt("limFg", limFgColor)
                    .putInt("limBg", limBgColor)
                    .putInt("srvX", srvX).putInt("srvY", srvY)
                    .putFloat("srvScale", srvScale)
                .putInt("srvFg", srvFg).putInt("srvBg", srvBg)
                .putInt("srvAlpha", srvAlpha).putBoolean("srvShow", srvShow)
                .putBoolean("etaShow", etaShow).putBoolean("navShow", navShow)
                .putBoolean("limShow", limShow)
                .putInt("dpiMain", dpiMain).putInt("dpiInst", dpiInst)
                .putInt("mapScale", mapScale)
                .putInt("lvInst", lvInst).putInt("lvMain", lvMain)
                .putBoolean("laneShow", laneShow)
                .putInt("laneX", laneX).putInt("laneY", laneY)
                .putFloat("laneScale", laneScale)
                .putInt("laneAlpha", laneAlpha).putInt("laneBg", laneBg)
                .putInt("laneFg", laneFg)
                .putBoolean("tmcShow", tmcShow)
                .putInt("tmcX", tmcX).putInt("tmcY", tmcY)
                .putInt("tmcW", tmcW).putInt("tmcH", tmcH)
                .putInt("tmcMarkBg", tmcMarkBg).putInt("tmcMarkFg", tmcMarkFg)
                .putBoolean("dnLamp", dnLamp).putBoolean("dnForce", dnForce)
                .putInt("dnStart", dnStart).putInt("dnEnd", dnEnd)
                .putBoolean("viewLock", viewLock)
                .putFloat("viewLevel", viewLevel)
                .putFloat("viewPitch", viewPitch)
                .putBoolean("instLock", instLock)
                .putFloat("instPitch", instPitch)
                .putBoolean("redEdge", redEdge).putBoolean("vehAudio", vehAudio)
                .putBoolean("nativeEnhance", nativeEnhance)
                .putBoolean("overlayOff", overlayOff)
                .putBoolean("dbgNoLaneHook", dbgNoLaneHook)
                .putBoolean("dbgNoNaviHook", dbgNoNaviHook)
                .putBoolean("dbgNoIconHook", dbgNoIconHook)
                    .commit();
            Log.w(TAG, "config saved");
        } catch (Throwable t) {
            Log.w(TAG, "config save failed", t);
        }
    }

    /** 调参 App 下发：校验范围后保存。 */
    static synchronized void applyRemote(Context c,
                                         int eX, int eY, float eS,
                                         int eAlpha, int eFg, int eBg,
                                         int nX, int nY, float nS,
                                         int nAlpha, int nFg, int nBg) {
        x = clampInt(eX, 0, 4000);
        y = clampInt(eY, 0, 2000);
        scale = clampFloat(eS, 0.4f, 3.0f);
        alpha = clampInt(eAlpha, 0, 255);
        fgColor = 0xFF000000 | (eFg & 0x00FFFFFF);
        bgColor = 0xFF000000 | (eBg & 0x00FFFFFF);

        navX = clampInt(nX, 0, 4000);
        navY = clampInt(nY, 0, 2000);
        navScale = clampFloat(nS, 0.4f, 3.0f);
        navAlpha = clampInt(nAlpha, 0, 255);
        navFgColor = 0xFF000000 | (nFg & 0x00FFFFFF);
        navBgColor = 0xFF000000 | (nBg & 0x00FFFFFF);
        save(c);
    }

    /** 限速道路卡调参。 */
    static synchronized void applyLim(Context c, int x, int y, float sc,
                                      int a, int fg, int bg) {
        limX = clampInt(x, 0, 4000);
        limY = clampInt(y, 0, 2000);
        limScale = clampFloat(sc, 0.4f, 3.0f);
        limAlpha = clampInt(a, 0, 255);
        limFgColor = 0xFF000000 | (fg & 0x00FFFFFF);
        limBgColor = (bg >>> 24) == 0 ? (0xFF000000 | (bg & 0x00FFFFFF)) : bg;
        save(c);
    }

    /** 服务区卡调参（中心点 + 缩放）。 */
    static synchronized void setShow(Context c, boolean eta, boolean nav) {
        etaShow = eta;
        navShow = nav;
        save(c);
    }

    static synchronized void applyMapScale(Context c, int v) {
        mapScale = clampInt(v, 5, 20);
        save(c);
    }

    /** 视野级别：仪表 / 中控，范围 0~17（17=最近）。 */
    static synchronized void applyViews(Context c, int inst, int main) {
        lvInst = clampInt(inst, 0, 20);
        lvMain = clampInt(main, 0, 17);
        save(c);
    }

    /** v303：一键隐藏全部组件（不绘制）配置。 */
    static synchronized void applyOverlayOff(Context c, boolean off) {
        overlayOff = off;
        save(c);
    }

    /** v299 诊断：设置"跳过哪些 native 钩子"（改后重启高德生效）。 */
    static synchronized void applyDbgFlags(Context c, boolean noLane,
                                           boolean noNavi, boolean noIcon) {
        dbgNoLaneHook = noLane;
        dbgNoNaviHook = noNavi;
        dbgNoIconHook = noIcon;
        save(c);
    }

    /** 车道条：开关/位置/缩放/透明度/背景色/前景色（bg=0 用默认蓝底；fg 默认白色）。 */
    /** v310：全程路况条 显示/位置/宽高/车标颜色。 */
    static synchronized void applyTmc(Context c, boolean show, int x, int y, int w, int h,
                                     int markBg, int markFg) {
        tmcShow = show;
        tmcX = clampInt(x, 0, 1920);
        tmcY = clampInt(y, 0, 720);
        /* 防御：0 值（异常广播）不要压成 4x40 的“隐形条”，回落默认 */
        tmcW = w <= 0 ? DEF_TMC_W : clampInt(w, 4, 200);
        tmcH = h <= 0 ? DEF_TMC_H : clampInt(h, 40, 610);
        tmcMarkBg = (markBg >>> 24) == 0 ? DEF_TMC_MARK_BG : markBg;
        tmcMarkFg = (markFg >>> 24) == 0 ? DEF_TMC_MARK_FG : markFg;
        save(c);
    }

    static synchronized void applyLane(Context c, boolean show, int x, int y, float sc,
                                       int a, int bg, int fg) {
        laneShow = show;
        laneX = clampInt(x, 0, 1920);
        laneY = clampInt(y, 0, 720);
        laneScale = clampFloat(sc, 0.4f, 3.0f);
        laneAlpha = clampInt(a, 0, 255);
        laneBg = bg == 0 ? 0 : (0xFF000000 | (bg & 0x00FFFFFF));
        laneFg = (fg >>> 24) == 0 ? DEF_LANE_FG : (0xFF000000 | (fg & 0x00FFFFFF));
        save(c);
    }

    /** 日夜模式：跟随大灯 / 强制夜间时间段（分钟，0~1439）。 */
    static synchronized void applyDayNight(Context c, boolean lampFollow, boolean forceNight,
                                           int start, int end) {
        dnLamp = lampFollow;
        dnForce = forceNight;
        dnStart = clampInt(start, 0, 1439);
        dnEnd = clampInt(end, 0, 1439);
        save(c);
    }

    static synchronized void applyDpi(Context c, int main, int inst) {
        dpiMain = clampInt(main, 0, 640);
        dpiInst = clampInt(inst, 0, 640);
        save(c);
    }

    static synchronized void setLimShow(Context c, boolean show) {
        limShow = show;
        save(c);
    }

    static synchronized void applySrv(Context c, int x, int y, float sc) {
        applySrv(c, x, y, sc, srvFg, srvBg, srvAlpha, srvShow);
    }

    static synchronized void applySrv(Context c, int x, int y, float sc, int fg, int bg,
                                      int alpha, boolean show) {
        srvFg = 0xFF000000 | (fg & 0x00FFFFFF);
        srvBg = 0xFF000000 | (bg & 0x00FFFFFF);
        srvAlpha = clampInt(alpha, 0, 255);
        srvShow = show;
        srvX = clampInt(x, 0, 4000);
        srvY = clampInt(y, 0, 2000);
        srvScale = clampFloat(sc, 0.4f, 3.0f);
        save(c);
    }

    static synchronized void resetToDefault(Context c) {
        x = DEF_X;
        y = DEF_Y;
        scale = DEF_SCALE;
        alpha = DEF_ALPHA;
        fgColor = DEF_FG;
        bgColor = DEF_BG;
        navX = DEF_NAV_X;
        navY = DEF_NAV_Y;
        navScale = DEF_NAV_SCALE;
        navAlpha = DEF_NAV_ALPHA;
        navFgColor = DEF_NAV_FG;
        navBgColor = DEF_NAV_BG;
        limX = DEF_LIM_X;
        limY = DEF_LIM_Y;
        limScale = DEF_LIM_SCALE;
        limAlpha = 255;
        limFgColor = 0xFFFFFFFF;
        limBgColor = 0xFF000000;
        srvX = DEF_SRV_X;
        srvY = DEF_SRV_Y;
        srvScale = DEF_SRV_SCALE;
        srvFg = 0xFFFFFFFF;
        srvBg = 0xFF14684A;
        srvAlpha = 255;
        srvShow = true;
        etaShow = true;
        navShow = true;
        limShow = true;
        dpiMain = 0;
        dpiInst = 0;
        mapScale = 15;
        lvInst = 15;
        lvMain = 15;
        laneShow = true;
        laneX = DEF_LANE_X;
        laneY = DEF_LANE_Y;
        laneScale = DEF_LANE_SCALE;
        laneAlpha = DEF_LANE_ALPHA;
        laneBg = DEF_LANE_BG;
        laneFg = DEF_LANE_FG;
        tmcShow = DEF_TMC_ON;
        tmcX = DEF_TMC_X;
        tmcY = DEF_TMC_Y;
        tmcW = DEF_TMC_W;
        tmcH = DEF_TMC_H;
        tmcMarkBg = DEF_TMC_MARK_BG;
        tmcMarkFg = DEF_TMC_MARK_FG;
        dnLamp = false;
        dnForce = true;
        dnStart = DEF_NIGHT_START;
        dnEnd = DEF_NIGHT_END;
        overlayOff = false;
        dbgNoLaneHook = false;
        dbgNoNaviHook = false;
        dbgNoIconHook = false;
        save(c);
    }

    private static int clampInt(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static float clampFloat(float v, float lo, float hi) {
        if (Float.isNaN(v)) {
            return lo;
        }
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
