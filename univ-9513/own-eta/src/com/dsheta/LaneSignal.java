package com.dsheta;

import android.util.Log;

/**
 * 主屏车道指引硬信号（native 钩子 -> Java）。
 *
 * 由 libdsheta.so 的 ds_lane_main_hook.c 在 lane 组件显示/隐藏时回调：
 *   kind=1: 导航主屏车道指引可见性变化 a=0/1  （hmi::OnTrafficLaneVisibleChanged）
 *   kind=2: 巡航主屏车道指引可见性变化 a=0/1  （CCruiseLaneInfoComponent::UpdateVisible）
 *   kind=3: 导航 Show/Hide HMI 事件 a=1 显示 / a=0 隐藏
 *   kind=4: 巡航 Show/Hide HMI 事件 a=1 显示 / a=0 隐藏
 */
public final class LaneSignal {

    private static final String TAG = "DshEta";

    private static volatile int naviVis = -1;
    private static volatile int cruiseVis = -1;
    private static volatile int events = 0;

    private LaneSignal() {
    }

    /** native 回调入口（可能在渲染线程调用，不要做重活）。 */
    public static void onNativeMainLane(int kind, int a, int b) {
        try {
            events++;
            switch (kind) {
                case 1:
                    if (naviVis == a) {
                        return;
                    }
                    naviVis = a;
                    Log.w(TAG, "MAIN LANE navi vis=" + a + " (native)");
                    LaneBarOverlay.onMainLaneVisible(true, a == 1);
                    break;
                case 2:
                    if (cruiseVis == a) {
                        return;
                    }
                    cruiseVis = a;
                    Log.w(TAG, "MAIN LANE cruise vis=" + a + " (native)");
                    LaneBarOverlay.onMainLaneVisible(false, a == 1);
                    break;
                case 3:
                    Log.w(TAG, "MAIN LANE navi event show=" + (a == 1));
                    if (a != 0) {
                        LaneBarOverlay.onMainLaneShowEvent(true);
                    }
                    break;
                case 4:
                    Log.w(TAG, "MAIN LANE cruise event show=" + (a == 1));
                    if (a != 0) {
                        LaneBarOverlay.onMainLaneShowEvent(false);
                    }
                    break;
                default:
                    break;
            }
        } catch (Throwable t) {
            Log.w(TAG, "onNativeMainLane failed", t);
        }
    }

    public static int naviVisible() {
        return naviVis;
    }

    public static int cruiseVisible() {
        return cruiseVis;
    }

    public static int eventCount() {
        return events;
    }
}
