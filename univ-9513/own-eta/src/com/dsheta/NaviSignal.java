package com.dsheta;

import android.util.Log;

/**
 * 导航状态精准信号（v275）：由 native 钩子直接回调。
 *
 * libhsl 的 hsl::GuideInfoExport::OnStartNavi / OnEndStopNavi 是导航开始/结束的准确时机，
 * 比"广播数据超时 7 秒"精确。收到结束信号时立即隐藏 ETA/导航卡/服务区卡/限速卡。
 */
public final class NaviSignal {

    private static final String TAG = "DshEta";

    private NaviSignal() {
    }

    /** native 回调：state=1 导航开始；state=0 导航结束。 */
    public static void onNativeNavi(int state) {
        try {
            DshLog.w("NaviSignal", state == 1 ? "start (native)" : "end (native)");
            NativeBridge.crumb("J.NaviSig", state);
            if (state == 1) {
                EtaBootstrap.onNaviStartNative();
            } else {
                EtaBootstrap.onNaviEndNative();
            }
        } catch (Throwable t) {
            Log.w(TAG, "onNativeNavi failed", t);
        }
    }
}
