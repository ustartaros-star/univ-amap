package com.dsheta;

import android.content.Context;
import android.util.Log;

/**
 * v303：一键隐藏全部组件（不绘制，节省资源）。
 *
 * 打开后：立即把 ETA / 导航卡 / 服务区 / 限速 / 车道指引 的悬浮窗从 WindowManager 移除，
 * 并让各 overlay 的 ensureAttached / update / render 直接短路（不再绘制、不再做无谓计算）；
 * 关闭后：下一次数据到来时自动重新挂载窗口并恢复绘制。
 * 主要用于投屏、巡航等长时间不需要显示组件的场景。
 */
final class OverlayControl {

    private static final String TAG = "DshEta";

    static volatile boolean suppressed = false;

    private OverlayControl() {
    }

    /** 广播/调参入口：切换"一键隐藏"，并持久化。 */
    static synchronized void apply(Context ctx, boolean on) {
        if (ctx != null) {
            try {
                EtaConfig.applyOverlayOff(ctx, on);
            } catch (Throwable ignore) {
            }
        }
        setAll(on);
        Log.w(TAG, "overlay hidden(no-draw)=" + on);
        try {
            DshLog.w("Overlay", "no-draw=" + on
                    + (on ? " (all overlays detached)" : " (restore)"));
        } catch (Throwable ignore) {
        }
    }

    /** 启动/广播共用：设置所有 overlay 的挂起状态。 */
    static synchronized void setAll(boolean on) {
        suppressed = on;
        try {
            EtaOverlay.setSuppressed(on);
        } catch (Throwable t) {
            Log.w(TAG, "eta suppress failed", t);
        }
        try {
            NavCardOverlay.setSuppressed(on);
        } catch (Throwable t) {
            Log.w(TAG, "nav suppress failed", t);
        }
        try {
            ServiceAreaOverlay.setSuppressed(on);
        } catch (Throwable t) {
            Log.w(TAG, "srv suppress failed", t);
        }
        try {
            SpeedLimitOverlay.setSuppressed(on);
        } catch (Throwable t) {
            Log.w(TAG, "lim suppress failed", t);
        }
        try {
            try {
            RouteTrafficBarOverlay.setSuppressed(on);
        } catch (Throwable t) {
            Log.w(TAG, "tmc bar suppress failed", t);
        }
        LaneBarOverlay.setSuppressed(on);
        } catch (Throwable t) {
            Log.w(TAG, "lane suppress failed", t);
        }
    }
}
