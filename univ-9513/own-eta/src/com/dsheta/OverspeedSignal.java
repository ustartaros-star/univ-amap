package com.dsheta;

import android.util.Log;

/**
 * 超速红边呼吸光 —— 副屏镜像（v261，native 硬信号驱动）。
 *
 * 数据来源：ds_overspeed_hook.c 钩主屏红边的最终显示层（HMI Scene setVisibleFullScreenOverSpeed）。
 * 一致性修复（v261）：
 *   1) 只认"最近被激活的场景"：场景 true 即成为 activeScene；该场景 false 立即隐藏，
 *      其它未使用场景残留的 true 不再把 overlay 卡住（主屏不红副屏红的根因）。
 *   2) 隐藏防抖不再被高频事件不断重置（guide/HMI 事件只在变化时回调）。
 *   3) 所有状态变化记录到回环日志（DshLog），便于事后逐帧/日志对齐。
 */
public final class OverspeedSignal {

    private static final String TAG = "DshEta";
    private static final long HIDE_DELAY_MS = 250L;   /* 尽量贴近主屏（实测约0.2~0.3s内同步） */
    private static final int N = 8;

    private static final int[] sceneVis = new int[N];
    private static final int[] hmiVis = new int[N];
    private static volatile int activeScene = -1;
    private static volatile int guideFull = 0;
    private static volatile int cameraType = 0;
    private static volatile int sceneHooks = 0;
    private static volatile int hmiHooks = 0;
    private static volatile int fullScreen = 0;
    private static volatile int events = 0;
    private static volatile long lastChangeMs = 0L;
    private static volatile boolean hidePosted = false;

    private static final android.os.Handler MAIN =
            new android.os.Handler(android.os.Looper.getMainLooper());

    private static final Runnable HIDE_TASK = new Runnable() {
        @Override
        public void run() {
            hidePosted = false;
            if (computeVisible() == 0) {
                setVisible(0);
            }
        }
    };

    private OverspeedSignal() {
    }

    private static int anyHmiVisible() {
        for (int i = 0; i < N; i++) {
            if (hmiVis[i] != 0) {
                return 1;
            }
        }
        return 0;
    }

    private static int computeVisible() {
        /* v266：巡航时主屏红边走的是 cameraOverSpeedType（0/1/2）而不是 scene 显隐函数；
           实测巡航 process 里 GuideLimitCameraType 每帧回调。type>=2（超速20%+）时同步显示。 */
        if (cameraType >= 2) {
            return 1;
        }
        if (sceneHooks > 0) {
            if (activeScene < 0) {
                return 0;
            }
            /* 交叉校验 HMI 层：主屏真正显示时 HMI 层也为 true，避免"只场景true但主屏没画"时误亮 */
            if (hmiHooks > 0) {
                return anyHmiVisible();
            }
            return 1;
        }
        if (hmiHooks > 0) {
            for (int i = 0; i < N; i++) {
                if (hmiVis[i] != 0) {
                    return 1;
                }
            }
            return 0;
        }
        return guideFull != 0 ? 1 : 0;
    }

    private static void setVisible(final int on) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (fullScreen == on) {
                        return;
                    }
                    fullScreen = on;
                    events++;
                    lastChangeMs = System.currentTimeMillis();
                    Log.w(TAG, "OVS visible=" + on + " type=" + cameraType
                            + " activeScene=" + activeScene);
                    DshLog.w("Ovs", "visible=" + on + " type=" + cameraType
                            + " activeScene=" + activeScene);
                    onVisibleChanged(on != 0, cameraType);
                } catch (Throwable ignore) {
                }
            }
        });
    }

    private static void onVisibleChanged(boolean on, int type) {
        try {
            RedEdgeOverlay.update(on && EtaConfig.redEdge, type);
        } catch (Throwable ignore) {
        }
    }

    private static void scheduleUpdate(final String why) {
        if (computeVisible() != 0) {
            MAIN.removeCallbacks(HIDE_TASK);
            hidePosted = false;
            setVisible(1);
        } else if (!hidePosted) {
            hidePosted = true;
            MAIN.postDelayed(HIDE_TASK, HIDE_DELAY_MS);
            DshLog.w("Ovs", "hide scheduled (" + why + ")");
        }
    }

    /** native 回调入口（渲染线程，轻量）。 */
    public static void onNativeOverspeed(int kind, int value, int src) {
        try {
            int v = value & 1;
            switch (kind) {
                case 2: {
                    if (src < 0 || src >= N) {
                        return;
                    }
                    int old = sceneVis[src];
                    sceneVis[src] = v;
                    if (v != 0) {
                        if (activeScene != src) {
                            activeScene = src;
                            DshLog.w("Ovs", "scene" + src + " ON -> active");
                            scheduleUpdate("scene-on");
                        }
                    } else {
                        DshLog.w("Ovs", "scene" + src + " OFF");
                        if (activeScene == src) {
                            activeScene = -1;
                            scheduleUpdate("active-scene-off");
                        }
                    }
                    if (old == v) {
                        DshLog.w("Ovs", "scene" + src + " repeat=" + v);
                    }
                    break;
                }
                case 3:
                    if (src < 0 || src >= N) {
                        return;
                    }
                    hmiVis[src] = v;
                    DshLog.w("Ovs", "hmi" + src + "=" + v);
                    if (sceneHooks == 0 || activeScene >= 0) {
                        scheduleUpdate("hmi");
                    }
                    break;
                case 4:
                    guideFull = v;
                    DshLog.w("Ovs", "guideFull=" + v);
                    if (sceneHooks == 0 && hmiHooks == 0) {
                        scheduleUpdate("guide");
                    }
                    break;
                case 1:
                    if (cameraType != value) {
                        cameraType = value;
                        DshLog.w("Ovs", "cameraType=" + value);
                        scheduleUpdate("cameraType");
                    }
                    break;
                default:
                    break;
            }
        } catch (Throwable t) {
            Log.w(TAG, "onNativeOverspeed failed", t);
        }
    }

    public static void setHooksInfo(int scene, int hmi) {
        sceneHooks = scene > 0 ? scene : 0;
        hmiHooks = hmi > 0 ? hmi : 0;
        DshLog.w("Ovs", "hooksInfo scene=" + sceneHooks + " hmi=" + hmiHooks);
    }

    /** 调试：强制显示/隐藏副屏红边（不依赖 native）。 */
    public static void forceShow(boolean on, int type) {
        try {
            RedEdgeOverlay.update(on, type);
        } catch (Throwable ignore) {
        }
    }

    public static void logStats() {
        StringBuilder sb = new StringBuilder();
        sb.append("full=").append(fullScreen).append(" type=").append(cameraType)
                .append(" events=").append(events)
                .append(" activeScene=").append(activeScene)
                .append(" sceneHooks=").append(sceneHooks)
                .append(" hmiHooks=").append(hmiHooks)
                .append(" sceneVis=");
        for (int i = 0; i < N; i++) {
            sb.append(sceneVis[i]);
        }
        sb.append(" hmiVis=");
        for (int i = 0; i < N; i++) {
            sb.append(hmiVis[i]);
        }
        sb.append(" guideFull=").append(guideFull);
        Log.w(TAG, "OVS stats " + sb);
        DshLog.w("Ovs", "stats " + sb);
    }

    public static int fullScreen() {
        return fullScreen;
    }

    public static int cameraType() {
        return cameraType;
    }

    public static int eventCount() {
        return events;
    }

    public static long lastChangeMs() {
        return lastChangeMs;
    }

    public static void reset() {
        for (int i = 0; i < N; i++) {
            sceneVis[i] = 0;
            hmiVis[i] = 0;
        }
        guideFull = 0;
        activeScene = -1;
        fullScreen = 0;
        RedEdgeOverlay.forceHide();
    }
}
