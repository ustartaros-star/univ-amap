package com.dsheta;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * 自绘「全程路况条」——样式对齐主屏右侧竖条：
 *   白色圆角描边轨道 + 按路况分段着色 + 白色圆形车标（内为蓝色飞镖箭头，随行程上移）。
 *
 * 车标圆比条更宽（可穿出条两侧），且**圆心对准当前路点**：
 *   - 起点(进度0)时圆心在柱子最底部，圆一半伸到柱子外下方；
 *   - 终点(进度1)时圆心在柱子最顶部。
 * 因此 View 在上下左右都预留了车标圆的外溢空间，窗口位置相应偏移，保证圆不被裁切。
 */
class RouteTrafficBarView extends View {

    private static final int COLOR_CLEAR = 0xFF1ABF54;   /* 畅通 */
    private static final int COLOR_SLOW = 0xFFFFC800;    /* 缓行 */
    private static final int COLOR_JAM = 0xFFFF3C00;     /* 拥堵 */
    private static final int COLOR_HEAVY = 0xFF8B1E1E;   /* 严重拥堵 */
    private static final int COLOR_NO_DATA = 0xFF2B70FF; /* 无路况数据（主屏为蓝色段） */
    private static final int COLOR_START = 0xFFCFCFCF;   /* 起点/已行驶段（灰色） */

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final Path markPath = new Path();
    private final RectF rect = new RectF();

    private int[] status = new int[0];
    private float[] percent = new float[0];
    private int totalDistance = 0;
    private int finishDistance = 0;
    private int barW = 24;
    private int barH = 452;
    private int markR = 19;
    private int padX = 0;
    private int padY = 0;
    private int viewW = 24;
    private int viewH = 452;
    private int markBg = 0xFFFFFFFF;
    private int markFg = 0xFF2B70FF;

    RouteTrafficBarView(Context c) {
        super(c);
    }

    /** 车标圆半径：比条更宽（0.8×条宽），但不超过高度的一半多。 */
    static int markerRadiusFor(int w, int h) {
        int r = Math.round(w * 0.8f);
        r = Math.min(r, Math.round(h * 0.42f));
        return Math.max(r, 6);
    }

    private static int[] metricsFor(int w, int h) {
        int r = markerRadiusFor(w, h);
        int px = Math.max(0, r - w / 2 + 2);   /* 左右外溢 */
        int py = r + 2;                        /* 上下外溢（圆心在柱底/柱顶时圆外溢） */
        return new int[]{r, px, py, w + 2 * px, h + 2 * py};
    }

    /** 窗口需要的宽/高（含车标圆外溢）。 */
    static int windowWidthFor(int w, int h) {
        return metricsFor(w, h)[3];
    }

    static int windowHeightFor(int w, int h) {
        return metricsFor(w, h)[4];
    }

    /** 车标圆占用的上下留白（窗口 y 需要向上偏移这么多）。 */
    static int windowPadY(int w, int h) {
        return metricsFor(w, h)[2];
    }

    void setBarSize(int w, int h) {
        int nw = Math.max(4, w);
        int nh = Math.max(24, h);
        int[] m = metricsFor(nw, nh);
        if (nw != barW || nh != barH || m[0] != markR || m[3] != viewW || m[4] != viewH) {
            barW = nw;
            barH = nh;
            markR = m[0];
            padX = m[1];
            padY = m[2];
            viewW = m[3];
            viewH = m[4];
            requestLayout();
            invalidate();
        }
    }

    void setMarkerColors(int bg, int fg) {
        markBg = bg;
        markFg = fg;
        invalidate();
    }

    void setData(int[] st, float[] pc, int total, int finish) {
        status = st == null ? new int[0] : st;
        percent = pc == null ? new float[0] : pc;
        totalDistance = total;
        finishDistance = finish;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(viewW, viewH);
    }

    private static int colorFor(int s) {
        switch (s) {
            case 1:
                return COLOR_CLEAR;
            case 2:
                return COLOR_SLOW;
            case 3:
                return COLOR_JAM;
            case 4:
                return COLOR_HEAVY;
            case 0:
                return COLOR_NO_DATA;   /* 主屏顶部/无数据段为蓝色 */
            case 10:
                return COLOR_START;     /* 起点/已行驶段为灰色 */
            default:
                return COLOR_START;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = barW;
        int h = barH;
        if (w <= 0 || h <= 0) {
            return;
        }
        float left = padX;
        float right = padX + w;
        float top = padY;
        float bottom = padY + h;
        float outerR = w / 2f;
        /* 白色轨道（主屏：24px 宽里白色描边 4px、内芯 16px） */
        int border = Math.max(2, Math.round(w * 4f / 24f));
        stroke.setStyle(Paint.Style.FILL);
        stroke.setColor(Color.WHITE);
        rect.set(left, top, right, bottom);
        canvas.drawRoundRect(rect, outerR, outerR, stroke);

        float innerL = left + border;
        float innerT = top + border;
        float innerR = right - border;
        float innerB = bottom - border;
        float innerW = innerR - innerL;
        float innerH = innerB - innerT;
        if (innerW <= 0 || innerH <= 0) {
            return;
        }

        /* 内芯按路况分段：从底(起点)到顶(终点)依次绘制（顶部段也填满圆角） */
        canvas.save();
        rect.set(innerL, innerT, innerR, innerB);
        float rr = Math.max(0, Math.min(innerW, innerH) / 2f);
        clipPath.reset();
        clipPath.addRoundRect(rect, rr, rr, Path.Direction.CW);
        canvas.clipPath(clipPath);
        paint.setColor(COLOR_START);
        canvas.drawRect(innerL, innerT, innerR, innerB, paint);

        int n = Math.min(status.length, percent.length);
        if (n > 0 && totalDistance > 0) {
            float y = innerB;
            for (int i = 0; i < n; i++) {
                float segH = Math.max(0f, percent[i]) * innerH;
                if (segH <= 0f) {
                    continue;
                }
                paint.setColor(colorFor(status[i]));
                canvas.drawRect(innerL, y - segH, innerR, y, paint);
                y -= segH;
                if (y <= innerT) {
                    break;
                }
            }
        }
        canvas.restore();

        /* 白色圆形车标：圆心=当前路点（起点在柱底、终点在柱顶），圆比条宽、穿出条外 */
        float p2 = 0f;
        if (totalDistance > 0) {
            p2 = finishDistance / (float) totalDistance;
        }
        p2 = Math.max(0f, Math.min(1f, p2));
        float cy = bottom - p2 * h;      /* p=0 -> 柱底；p=1 -> 柱顶 */
        float cx = left + w / 2f;
        paint.setColor(markBg);
        canvas.drawCircle(cx, cy, markR, paint);

        /* 车标内蓝色飞镖（尖角朝上、底部中间凹口，与主屏一致） */
        float a = markR;
        markPath.reset();
        markPath.moveTo(0f, -a * 0.78f);            /* 顶点（接近圆顶，仅留少量间距） */
        markPath.lineTo(a * 0.70f, a * 0.58f);       /* 右翼尖 */
        markPath.lineTo(0f, a * 0.20f);             /* 底部凹口 */
        markPath.lineTo(-a * 0.70f, a * 0.58f);      /* 左翼尖 */
        markPath.close();
        paint.setColor(markFg);
        canvas.save();
        canvas.translate(cx, cy);
        canvas.drawPath(markPath, paint);
        canvas.restore();
    }
}
