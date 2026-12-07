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
 * 车标圆比条更宽（可穿出路况条两侧），窗口宽度会自动包含圆的外溢部分。
 * 宽高完全按配置动态绘制（默认 24x452，与主屏条实测一致）。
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
    private int viewW = 38;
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

    /** 窗口需要多宽：车标圆左右外溢部分也要包含进来，否则会被窗口裁掉。 */
    static int windowWidthFor(int w, int h) {
        return Math.max(w, markerRadiusFor(w, h) * 2 + 2);
    }

    void setBarSize(int w, int h) {
        int nw = Math.max(4, w);
        int nh = Math.max(24, h);
        int nr = markerRadiusFor(nw, nh);
        int nvw = Math.max(nw, nr * 2 + 2);
        if (nw != barW || nh != barH || nr != markR || nvw != viewW) {
            barW = nw;
            barH = nh;
            markR = nr;
            viewW = nvw;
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
        setMeasuredDimension(viewW, barH);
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
        float offX = (getWidth() - w) / 2f;
        float left = offX;
        float right = offX + w;
        float outerR = w / 2f;
        /* 白色轨道（主屏：24px 宽里白色描边 4px、内芯 16px） */
        int border = Math.max(2, Math.round(w * 4f / 24f));
        stroke.setStyle(Paint.Style.FILL);
        stroke.setColor(Color.WHITE);
        rect.set(left, 0, right, h);
        canvas.drawRoundRect(rect, outerR, outerR, stroke);

        float innerL = left + border;
        float innerT = border;
        float innerR = right - border;
        float innerB = h - border;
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

        /* 白色圆形车标（比条宽、可穿出条外；内部蓝色飞镖箭头） */
        float p2 = 0f;
        if (totalDistance > 0) {
            p2 = finishDistance / (float) totalDistance;
        }
        p2 = Math.max(0f, Math.min(1f, p2));
        float avail = Math.max(0f, innerH - markR * 2f);
        float cy = innerB - markR - p2 * avail;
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
