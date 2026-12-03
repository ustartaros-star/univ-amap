package com.dsheta;

import android.view.View;

/**
 * 主屏车道条 View（高德自己 new 出来的 hh 实例）的引用。
 * 由 smali 钩子（nb.smali 里 hh 构造后）写入，LaneBarOverlay 用它判断
 * “主屏此刻是否真的在显示车道指引”，作为副屏车道条显示/隐藏的硬信号。
 */
public final class MainLaneRef {

    private static volatile Object view;

    private MainLaneRef() {
    }

    public static void set(Object v) {
        view = v;
    }

    /** 主屏车道条是否可见：是 View、VISIBLE 且还挂在父容器上。 */
    public static boolean visible() {
        try {
            Object v = view;
            if (!(v instanceof View)) {
                return false;
            }
            View view = (View) v;
            return view.getVisibility() == View.VISIBLE && view.getParent() != null;
        } catch (Throwable t) {
            return false;
        }
    }
}
