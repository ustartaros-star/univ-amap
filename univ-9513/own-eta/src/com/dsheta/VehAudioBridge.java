package com.dsheta;

import android.util.Log;

import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 车机导航音源桥（方案A实验，v271）。
 *
 * 背景：原厂 5.0.7 内置 com.incall 车机 SDK，能把导航注册为车机音频"音源"，
 *      车机按音源做混音与音量键分配（音乐共存 + 方向盘调导航音量）。
 *      9.5 的 APK 缺少这层集成，只能走标准 Android AudioFocus，于是要么压低音乐、
 *      要么（v269 起）不压低但方向盘调不到导航音量。
 *
 * 本类在导航 TTS 播放开始/结束时，通过移植进来的 com.incall SDK
 * （SourceMngProxy.requestSource）向车机注册/恢复音源：
 *   开始：requestSource(SourceType.NAVI = 11)
 *   结束：requestSource(getCurrentMediaSource()) 恢复正常媒体音源
 *
 * 全部使用反射调用，SDK 缺失/服务不可用时静默降级，不影响高德自身功能。
 * 开关：EtaConfig.vehAudio（默认 true），可广播 CMD=vehaudio --ei on 0 关闭。
 */
public final class VehAudioBridge {

    private static final String TAG = "DshEta";
    private static final int SOURCE_NAVI = 11;
    private static final int SOURCE_ONLINE_MUSIC = 4;

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();

    private static volatile boolean resolved = false;
    private static volatile boolean available = false;
    private static volatile Object proxy;
    private static volatile Method mRequestSource;
    private static volatile Method mGetCurrentMediaSource;
    private static volatile boolean active = false;
    private static volatile int calls = 0;

    private VehAudioBridge() {
    }

    private static synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            Class<?> c = Class.forName("com.incall.serversdk.source.SourceMngProxy");
            Method getInstance = c.getMethod("getInstance");
            Object inst = getInstance.invoke(null);
            if (inst == null) {
                Log.w(TAG, "VehAudio: SourceMngProxy.getInstance() null");
                return;
            }
            proxy = inst;
            mRequestSource = c.getMethod("requestSource", int.class);
            try {
                mGetCurrentMediaSource = c.getMethod("getCurrentMediaSource");
            } catch (Throwable ignore) {
                mGetCurrentMediaSource = null;
            }
            available = true;
            Log.w(TAG, "VehAudio: SDK ready " + c.getName());
            DshLog.w("VehAudio", "SDK ready " + c.getName());
        } catch (Throwable t) {
            Log.w(TAG, "VehAudio: SDK unavailable: " + t);
            DshLog.w("VehAudio", "SDK unavailable: " + t);
        }
    }

    private static boolean requestSource(int source) {
        try {
            Object r = mRequestSource.invoke(proxy, source);
            calls++;
            Log.w(TAG, "VehAudio: requestSource(" + source + ") -> " + r);
            DshLog.w("VehAudio", "requestSource(" + source + ") -> " + r);
            return r instanceof Boolean && (Boolean) r;
        } catch (Throwable t) {
            Log.w(TAG, "VehAudio: requestSource(" + source + ") failed: " + t);
            DshLog.w("VehAudio", "requestSource(" + source + ") failed: " + t);
            return false;
        }
    }

    private static int currentMediaSource() {
        try {
            if (mGetCurrentMediaSource != null) {
                Object r = mGetCurrentMediaSource.invoke(proxy);
                if (r instanceof Integer && (Integer) r > 0) {
                    return (Integer) r;
                }
            }
        } catch (Throwable ignore) {
        }
        return SOURCE_ONLINE_MUSIC;
    }

    /** 导航 TTS 开始（由 smali 插桩调用，可能在音频线程）。 */
    public static void onTtsStart() {
        if (!EtaConfig.vehAudio) {
            return;
        }
        if (!resolved) {
            resolve();
        }
        if (!available) {
            return;
        }
        WORK.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (active) {
                        return;
                    }
                    boolean ok = requestSource(SOURCE_NAVI);
                    active = true;
                    DshLog.w("VehAudio", "TTS start -> NAVI source ok=" + ok);
                } catch (Throwable t) {
                    Log.w(TAG, "VehAudio onTtsStart failed", t);
                }
            }
        });
    }

    /** 导航 TTS 结束。 */
    public static void onTtsEnd() {
        if (!EtaConfig.vehAudio) {
            return;
        }
        if (!resolved) {
            resolve();
        }
        if (!available) {
            return;
        }
        WORK.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!active) {
                        return;
                    }
                    int media = currentMediaSource();
                    boolean ok = requestSource(media);
                    active = false;
                    DshLog.w("VehAudio", "TTS end -> restore source " + media + " ok=" + ok);
                } catch (Throwable t) {
                    Log.w(TAG, "VehAudio onTtsEnd failed", t);
                }
            }
        });
    }

    public static void dump() {
        resolve();
        StringBuilder sb = new StringBuilder();
        sb.append("available=").append(available)
                .append(" active=").append(active)
                .append(" calls=").append(calls);
        try {
            if (proxy != null) {
                sb.append(" currentMedia=").append(currentMediaSource());
                Method m = proxy.getClass().getMethod("getCurrentSource");
                sb.append(" currentSource=").append(m.invoke(proxy));
            }
        } catch (Throwable ignore) {
        }
        Log.w(TAG, "VehAudio stats " + sb);
        DshLog.w("VehAudio", "stats " + sb);
    }
}
