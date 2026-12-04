package com.dsheta;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * JNI 桥：用于深度数据抓取（服务区设施信息等）。
 * 通过运行时替换 hsl::VRRouteImpl::OnObtainSAPAInfo 的 vtable 槽位，
 * 抓取引擎 SAPA 响应结构体并落盘，供后续解析。
 */
final class NativeBridge {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static volatile boolean laneHooksScheduled = false;
    private static volatile boolean laneHooksOk = false;

    /* v299 诊断：面包屑（崩溃时随 native crash 转储输出） */
    private static native void nativeCrumb(String tag, int v);

    static void crumb(String tag, int v) {
        try {
            if (!loaded || !avail) {
                return;
            }
            nativeCrumb(tag, v);
        } catch (Throwable ignore) {
        }
    }

    private static void markLoad(String s) {
        try {
            java.io.File f = new java.io.File("/sdcard/dsh_load.txt");
            java.io.FileOutputStream o = new java.io.FileOutputStream(f, true);
            o.write((s + "\n").getBytes("UTF-8"));
            o.close();
        } catch (Throwable ignore) {
        }
    }

    static void ensureLoaded() {
    }

    /** 主屏车道指引钩子：多次延迟尝试安装（libautonavi 需要等引擎加载后才有）。 */
    static void scheduleMainLaneHooks() {
        if (laneHooksScheduled || laneHooksOk) {
            return;
        }
        laneHooksScheduled = true;
        final long[] delays = {2500L, 5000L, 9000L, 15000L, 25000L, 40000L};
        for (int i = 0; i < delays.length; i++) {
            MAIN.postDelayed(new Runnable() {
                @Override
                public void run() {
                    tryInstallMainLaneHooks();
                }
            }, delays[i]);
        }
    }

    /** 立即尝试安装主屏车道指引钩子。 */
    static synchronized boolean tryInstallMainLaneHooks() {
        if (laneHooksOk) {
            return true;
        }
        if (!ensure()) {
            return false;
        }
        try {
            if (EtaConfig.dbgNoLaneHook) {
                /* v299 诊断开关：跳过车道硬信号钩子，只装其它 */
                Log.w(TAG, "dbgNoLaneHook=true -> skip lane hooks");
                laneHooksOk = true;
                MAIN.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        installSecondaryHooks();
                    }
                }, 4000L);
                return true;
            }
            boolean ok = nativeInstallMainLaneHooks(LaneSignal.class);
            Log.w(TAG, "installMainLaneHooks ok=" + ok);
            if (ok) {
                laneHooksOk = true;
                MAIN.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        logMainLaneStats();
                    }
                }, 3000L);
                MAIN.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        installSecondaryHooks();
                    }
                }, 4000L);
            }
            return ok;
        } catch (Throwable t) {
            Log.w(TAG, "installMainLaneHooks failed: " + t);
            return false;
        }
    }

    /** 第二轮钩子（视野/超速/导航信号/图标映射），可按调试开关跳过部分。 */
    static void installSecondaryHooks() {
        try {
            installViewProbe();
            installOverspeedHooks();
            if (!EtaConfig.dbgNoNaviHook) {
                installNaviSignal();
            } else {
                Log.w(TAG, "dbgNoNaviHook=true -> skip NaviSignal");
            }
            if (!EtaConfig.dbgNoIconHook) {
                installIconMap();
            } else {
                Log.w(TAG, "dbgNoIconHook=true -> skip IconMap");
            }
            /* 启动阶段只下发配置，真正纠偏由主线程 tick 在 15s 后做（避免引擎初始化期崩溃） */
            setViewLockConfig(EtaConfig.viewLock, EtaConfig.viewLevel,
                    EtaConfig.viewPitch);
            setInstLockConfig(EtaConfig.instLock, EtaConfig.lvInst,
                    EtaConfig.instPitch);
        } catch (Throwable t) {
            Log.w(TAG, "installSecondaryHooks failed: " + t);
        }
    }

    static int mainLaneHooksInstalled() {
        try {
            return nativeMainLaneHooksInstalled();
        } catch (Throwable t) {
            return -1;
        }
    }

    static int mainLaneState() {
        try {
            return nativeMainLaneState();
        } catch (Throwable t) {
            return -1;
        }
    }

    static void logMainLaneStats() {
        try {
            nativeMainLaneLogStats();
        } catch (Throwable t) {
            Log.w(TAG, "logMainLaneStats failed: " + t);
        }
    }

    static int dumpLaneData(String path) {
        try {
            return nativeDumpLaneData(path);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native boolean nativeInstallMainLaneHooks(Class<?> sink);

    /* ===== 主屏视野/比例尺/俯仰 探针（第二轮） ===== */
    static boolean installViewProbe() {
        if (!ensure()) {
            return false;
        }
        try {
            boolean ok = nativeInstallViewProbe();
            Log.w(TAG, "installViewProbe ok=" + ok);
            return ok;
        } catch (Throwable t) {
            Log.w(TAG, "installViewProbe failed: " + t);
            return false;
        }
    }

    static void viewProbe() {
        try {
            nativeViewProbe();
        } catch (Throwable t) {
            Log.w(TAG, "viewProbe failed: " + t);
        }
    }

    /** 主屏视野锁定：lock=1 时把主屏比例尺固定为 level（<0 不强制）、俯仰固定为 pitch（<0 不强制）。 */
    static void applyViewLock(boolean lock, float level, float pitch) {
        if (!ensure()) {
            return;
        }
        try {
            if (level > 20f) {
                level = 20f;
            }
            if (level < 0f) {
                level = -1f;
            }
            if (pitch > 89f) {
                pitch = 89f;
            }
            nativeViewLockSet(lock ? 1 : 0, level, pitch);
            if (lock) {
                ensureViewTick();
            }
            Log.w(TAG, "applyViewLock lock=" + lock + " level=" + level + " pitch=" + pitch);
        } catch (Throwable t) {
            Log.w(TAG, "applyViewLock failed: " + t);
        }
    }

    static void logViewStats() {
        try {
            nativeViewLogStats();
        } catch (Throwable t) {
            Log.w(TAG, "logViewStats failed: " + t);
        }
    }

    /** 副屏（仪表）视野锁定：native 直控 engine 5 的 MapViewBaseImpl（比例尺+俯仰）。 */
    static boolean applyInstLock(boolean lock, float level, float pitch) {        if (!ensure()) {
            return false;
        }
        try {
            if (level > 20f) {
                level = 20f;
            }
            if (level < 0f) {
                level = -1f;
            }
            if (pitch > 89f) {
                pitch = 89f;
            }
            boolean ok = nativeInstLockSet(lock ? 1 : 0, level, pitch);
            if (lock) {
                ensureViewTick();
            }
            Log.w(TAG, "applyInstLock lock=" + lock + " level=" + level + " pitch=" + pitch
                    + " ok=" + ok);
            return ok;
        } catch (Throwable t) {
            Log.w(TAG, "applyInstLock failed: " + t);
            return false;
        }
    }

    static float viewCurrentLevel() {
        try {
            return nativeViewGetLevel();
        } catch (Throwable t) {
            return -1f;
        }
    }

    private static native void nativeViewLockSet(int lock, float level, float pitch);
    private static native boolean nativeInstLockSet(int lock, float level, float pitch);    /* ===== v250b：视野锁定改为主线程 tick 纠偏（不再从后台线程调用引擎，规避崩溃） ===== */
    private static volatile boolean tickStarted = false;
    private static final Runnable VIEW_TICK = new Runnable() {
        @Override
        public void run() {
            try {
                if (EtaConfig.viewLock) {
                    nativeViewTick();
                }
                if (EtaConfig.instLock) {
                    nativeInstTick();
                }
            } catch (Throwable t) {
                Log.w(TAG, "viewTick failed: " + t);
            }
            MAIN.postDelayed(this, 2500L);
        }
    };

    static void ensureViewTick() {
        if (tickStarted) {
            return;
        }
        tickStarted = true;
        MAIN.postDelayed(VIEW_TICK, 15000L);   /* 启动后先等 15s，避开引擎初始化 */
    }

    static void setViewLockConfig(boolean lock, float level, float pitch) {
        try {
            if (level > 20f) {
                level = 20f;
            }
            nativeViewLockConfig(lock ? 1 : 0, level, pitch);
            if (lock) {
                ensureViewTick();
            }
        } catch (Throwable t) {
            Log.w(TAG, "setViewLockConfig failed: " + t);
        }
    }

    static void setInstLockConfig(boolean lock, float level, float pitch) {
        try {
            if (level > 20f) {
                level = 20f;
            }
            nativeInstLockConfig(lock ? 1 : 0, level, pitch);
            if (lock) {
                ensureViewTick();
            }
        } catch (Throwable t) {
            Log.w(TAG, "setInstLockConfig failed: " + t);
        }
    }

    private static native void nativeViewLockConfig(int lock, float level, float pitch);

    private static native void nativeInstLockConfig(int lock, float level, float pitch);    private static native void nativeViewTick();

    private static native void nativeInstTick();

    /* ===== 主屏导航卡图标映射（v284） ===== */
    static boolean installIconMap() {
        if (!ensure()) {
            return false;
        }
        try {
            boolean ok = nativeInstallIconMap(IconMap.class);
            Log.w(TAG, "installIconMap ok=" + ok);
            DshLog.w("IconMap", "installIconMap ok=" + ok);
            return ok;
        } catch (Throwable t) {
            Log.w(TAG, "installIconMap failed: " + t);
            return false;
        }
    }

    private static native boolean nativeInstallIconMap(Class<?> sink);

    /* ===== 导航状态精准信号（v275） ===== */
    static boolean installNaviSignal() {
        if (!ensure()) {
            return false;
        }
        try {
            boolean ok = nativeInstallNaviSignal(NaviSignal.class);
            Log.w(TAG, "installNaviSignal ok=" + ok);
            DshLog.w("NaviSignal", "installNaviSignal ok=" + ok);
            return ok;
        } catch (Throwable t) {
            Log.w(TAG, "installNaviSignal failed: " + t);
            return false;
        }
    }

    private static native boolean nativeInstallNaviSignal(Class<?> sink);
    /* ===== 超速红边呼吸光（v260：native 硬信号，钩主屏红边最终显示层） ===== */
    static boolean installOverspeedHooks() {
        if (!ensure()) {
            return false;
        }
        try {
            int ok = nativeInstallOverspeedHooks(OverspeedSignal.class);
            int st = nativeOverspeedState();
            int scene = (st >> 5) & 0xf;
            int hmi = (st >> 9) & 0xf;
            OverspeedSignal.setHooksInfo(scene, hmi);
            DshLog.w("Ovs", "installOverspeedHooks ok=" + ok + " scene=" + scene
                    + " hmi=" + hmi);
            Log.w(TAG, "installOverspeedHooks ok=" + ok + " scene=" + scene + " hmi=" + hmi);
            return ok >= 1;
        } catch (Throwable t) {
            Log.w(TAG, "installOverspeedHooks failed: " + t);
            return false;
        }
    }

    static void overspeedStats() {
        OverspeedSignal.logStats();
        try {
            nativeOverspeedStats();
        } catch (Throwable ignore) {
        }
    }

    static int overspeedState() {
        try {
            return nativeOverspeedState();
        } catch (Throwable t) {
            return -1;
        }
    }

    static void overspeedInject(int forceOn, int unused) {
        try {
            nativeOverspeedInject(forceOn > 0 ? 1 : 0, unused);
        } catch (Throwable t) {
            Log.w(TAG, "overspeedInject failed: " + t);
        }
    }

    private static native int nativeInstallOverspeedHooks(Class<?> sink);

    private static native int nativeOverspeedState();

    private static native void nativeOverspeedStats();

    private static native void nativeOverspeedInject(int force, int unused);




    static int dumpViewVtables(String path) {
        try {
            return nativeViewDump(path);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native int nativeViewDump(String path);

    private static native float nativeViewGetLevel();

    private static native void nativeViewLogStats();

    private static native boolean nativeInstallViewProbe();

    private static native void nativeViewProbe();

    private static native int nativeMainLaneHooksInstalled();

    private static native int nativeMainLaneState();

    private static native void nativeMainLaneLogStats();

    private static native int nativeDumpLaneData(String path);

    private static final String TAG = "DshEta";
    private static volatile boolean loaded = false;
    private static volatile boolean safeDisabledLogged = false;
    private static volatile boolean avail = false;

    private NativeBridge() {
    }

    /* v259：模拟器(houdini)默认禁用 native（钩子/引擎调用在 houdini 下偶发启动崩溃）；
       真车 ARM 上自动启用。可用广播 CMD=nativeon 打开（EtaConfig.nativeEnhance）。 */
    private static volatile boolean houdiniChecked = false;
    private static volatile boolean houdini = false;

    private static boolean isHoudini() {
        if (!houdiniChecked) {
            houdiniChecked = true;
            try {
                java.io.File f = new java.io.File("/proc/self/maps");
                if (f.exists()) {
                    java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(f));
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (line.contains("libhoudini")) {
                            houdini = true;
                            break;
                        }
                    }
                    br.close();
                }
            } catch (Throwable ignore) {
            }
        }
        return houdini;
    }

    static boolean nativeAllowed() {
        /* v260：按用户要求不再做 houdini 安全模式，始终启用 native 硬信号/钩子 */
        return true;
    }

    static String nativeMode() {
        return isHoudini() ? (EtaConfig.nativeEnhance ? "houdini+force" : "houdini-safe")
                : "arm-native";
    }

    private static synchronized boolean ensure() {
        if (!nativeAllowed()) {
            if (!safeDisabledLogged) {
                safeDisabledLogged = true;
                Log.w(TAG, "native disabled: houdini-safe mode (enable via EtaConfig.nativeEnhance)");
            }
            return false;
        }
        if (loaded) {
            return avail;
        }
        loaded = true;
        try {
            System.loadLibrary("dsheta");
            avail = true;
            markLoad("ok"); Log.w(TAG, "native bridge loaded");
        } catch (Throwable t) {
            markLoad("fail:" + t); Log.w(TAG, "native bridge load failed: " + t);
            avail = false;
        }
        return avail;
    }

    /** 安装 SAPA 数据钩子；dumpPath 为落盘文件路径。 */
    static boolean installSapaHook(String dumpPath) {
        if (!ensure()) {
            return false;
        }
        try {
            boolean ok = nativeInstallSapaHook(dumpPath);
            Log.w(TAG, "installSapaHook ok=" + ok + " path=" + dumpPath);
            return ok;
        } catch (Throwable t) {
            Log.w(TAG, "installSapaHook failed: " + t);
            return false;
        }
    }

    /** 钩子触发次数。 */
    static int sapaHookStats() {
        if (!ensure()) {
            return -1;
        }
        try {
            return nativeSapaHookStats();
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native boolean nativeInstallSapaHook(String dumpPath);

    private static native int nativeSapaHookStats();
    /** 在进程内存中扫描字符串，dump 命中周边结构到 outPath；返回命中数。 */
    static int scanProcessMemory(String name, String outPath, int radius, int maxHits) {
        if (!ensure()) {
            return -1;
        }
        try {
            return nativeScanProcessMemory(name, outPath, radius, maxHits);
        } catch (Throwable t) {
            Log.w(TAG, "scanProcessMemory failed: " + t);
            return -1;
        }
    }

    static boolean installConvertHook(String dumpPath) {
        if (!ensure()) {
            return false;
        }
        try {
            return nativeInstallConvertHook(dumpPath);
        } catch (Throwable t) {
            Log.w(TAG, "installConvertHook failed: " + t);
            return false;
        }
    }

    static int convertHookStats() {
        if (!ensure()) {
            return -1;
        }
        try {
            return nativeConvertHookStats();
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native boolean nativeInstallConvertHook(String dumpPath);

    private static native int nativeConvertHookStats();

    static int facilityTypeHookStats() {
        if (!ensure()) {
            return -1;
        }
        try {
            return nativeFacilityTypeHookStats();
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native int nativeFacilityTypeHookStats();

    static boolean installAsvgHook() {
        if (!ensure()) {
            return false;
        }
        try {
            return nativeInstallAsvgHook();
        } catch (Throwable t) {
            Log.w(TAG, "installAsvgHook failed: " + t);
            return false;
        }
    }

    static int asvgHookStats() {
        if (!ensure()) {
            return -1;
        }
        try {
            return nativeAsvgHookStats();
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native boolean nativeInstallAsvgHook();

    private static native int nativeAsvgHookStats();

    static boolean setSvgDumpDir(String dir) {
        if (!ensure()) {
            return false;
        }
        try {
            return nativeSetSvgDumpDir(dir);
        } catch (Throwable t) {
            return false;
        }
    }

    static int renderSvgAll(String inDir, String outDir) {
        if (!ensure()) {
            return -1;
        }
        try {
            return nativeRenderSvgAll(inDir, outDir);
        } catch (Throwable t) {
            Log.w(TAG, "renderSvgAll failed: " + t);
            return -1;
        }
    }

    static int svgDumpCount() {
        if (!ensure()) {
            return -1;
        }
        try {
            return nativeSvgDumpCount();
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native boolean nativeSetSvgDumpDir(String dir);

    private static native int nativeRenderSvgAll(String inDir, String outDir);

    private static native int nativeSvgDumpCount();

    static boolean installFacilityHooks() {
        if (!ensure()) {
            return false;
        }
        try {
            return nativeInstallFacilityHooks();
        } catch (Throwable t) {
            Log.w(TAG, "installFacilityHooks failed: " + t);
            return false;
        }
    }

    static int[] getFacilityTypes(int slot) {
        if (!ensure()) {
            return null;
        }
        try {
            return nativeGetFacilityTypes(slot);
        } catch (Throwable t) {
            return null;
        }
    }

    static int facilityHookCalls() {
        if (!ensure()) {
            return -1;
        }
        try {
            return nativeGetFacilityHookCalls();
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native boolean nativeInstallFacilityHooks();

    private static native int[] nativeGetFacilityTypes(int slot);

    private static native int nativeGetFacilityHookCalls();

    static int safeScan(String name, String outPath, int radius, int maxHits) {
        if (!ensure()) {
            return -1;
        }
        try {
            return nativeSafeScan(name, outPath, radius, maxHits);
        } catch (Throwable t) {
            Log.w(TAG, "safeScan failed: " + t);
            return -1;
        }
    }

    private static native int nativeSafeScan(String name, String outPath,
                                             int radius, int maxHits);

    static int extractSapaJson(String needle, String verifyName, String outPath, int maxBytes) {
        if (!ensure()) {
            return -1;
        }
        try {
            return nativeExtractSapaJson(needle, verifyName, outPath, maxBytes);
        } catch (Throwable t) {
            Log.w(TAG, "extractSapaJson failed: " + t);
            return -1;
        }
    }

    private static native int nativeExtractSapaJson(String needle, String verifyName,
                                                    String outPath, int maxBytes);

    static int safeScan16(String name, String outPath, int radius, int maxHits) {
        if (!ensure()) {
            return -1;
        }
        try {
            return nativeSafeScan16(name, outPath, radius, maxHits);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native int nativeSafeScan16(String name, String outPath,
                                               int radius, int maxHits);

    static boolean installFillHook() {
        if (!ensure()) {
            return false;
        }
        try {
            return nativeInstallFillHook();
        } catch (Throwable t) {
            return false;
        }
    }

    static int fillHookCount() {
        if (!ensure()) {
            return -1;
        }
        try {
            return nativeFillHookCount();
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native boolean nativeInstallFillHook();

    private static native int nativeFillHookCount();

    static int dumpFill(String path) {
        if (!ensure()) {
            return -1;
        }
        try {
            return nativeDumpFill(path);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native int nativeDumpFill(String path);

    private static native int nativeScanProcessMemory(String name, String outPath,
                                                      int radius, int maxHits);

    static void setMapScale(int v) {
        try {
            nativeSetMapScale(v);
        } catch (Throwable t) {
            Log.w(TAG, "nativeSetMapScale failed", t);
        }
    }

    static int scaleHookStats() {
        try {
            return nativeScaleHookStats();
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native void nativeSetMapScale(int v);

    private static native int nativeScaleHookStats();
}
