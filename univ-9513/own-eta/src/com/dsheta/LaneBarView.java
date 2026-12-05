package com.dsheta;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 自绘车道条：圆角蓝底 + 等宽格子 + 居中箭头 + 相邻箭头正中画白色分隔线。
 * 不做“推荐车道高亮”（Java 侧拿不到高德引擎的最推荐车道索引，误报率高）。
 */
class LaneBarView extends View {

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bgRect = new RectF();
    private final Path clipPath = new Path();
    private final List<Bitmap> crops = new ArrayList<>();

    private int bgColor = 0xFF1E63D8;
    private int fgColor = 0xFFFFFFFF;
    private int viewH = 115;
    private float padH;
    private float padV;
    private float gap;
    private float innerH;
    private float corner;
    private float cellW;
    private float segTop;
    private float segBottom;

    LaneBarView(Context c) {
        super(c);
        bgPaint.setStyle(Paint.Style.FILL);
        linePaint.setColor(0x88FFFFFF);
        linePaint.setStrokeWidth(1.5f);
    }

    void setBgColor(int color) {
        bgColor = color;
        invalidate();
    }

    /** v288：前景色（主箭头/分隔线），与调参 App 的车道条前景色共用。 */
    void setFgColor(int color) {
        fgColor = color;
        linePaint.setColor((0x88 << 24) | (color & 0x00FFFFFF));
        invalidate();
    }

    void setLanes(List<Bitmap> sprites, int w, int h) {
        crops.clear();
        viewH = Math.max(1, h);
        padV = viewH * 0.18f;
        padH = viewH * 0.08f;
        gap = viewH * 0.08f;
        innerH = viewH - padV * 2;
        corner = viewH * 0.16f;
        segTop = viewH * 0.12f;
        segBottom = viewH * 0.88f;

        float maxW = 0;
        if (sprites != null) {
            for (Bitmap b : sprites) {
                if (b == null || b.isRecycled()) {
                    continue;
                }
                Rect r = contentBounds(b);
                if (r == null) {
                    continue;
                }
                Bitmap c = null;
                try {
                    c = Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height());
                } catch (Throwable ignore) {
                }
                if (c == null) {
                    continue;
                }
                float dw = c.getWidth() * innerH / c.getHeight();
                if (dw > maxW) {
                    maxW = dw;
                }
                crops.add(c);
            }
        }
        cellW = maxW + viewH * 0.16f + gap;
        float total = padH * 2 + cellW * crops.size();
        setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                Math.max(1, Math.round(total)), viewH));
        requestLayout();
        invalidate();
    }

    int laneCount() {
        return crops.size();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        /* v304：没有车道内容时绝不画背景（此前"隐藏再恢复"会把空视图画成一整块蓝）；
         * 尺寸异常的兜底：正常卡片高度 <= CARD_H，出现超大尺寸说明布局状态异常，直接跳过绘制。 */
        if (crops.isEmpty() || w <= 0 || h <= 0) {
            return;
        }
        if (w > 2400 || h > 420) {
            android.util.Log.w("DshLane", "lane bar draw skipped: unexpected size "
                    + w + "x" + h);
            return;
        }
        bgRect.set(0, 0, w, h);
        bgPaint.setColor(bgColor);
        canvas.drawRoundRect(bgRect, corner, corner, bgPaint);
        int n = crops.size();
        RectF[] dsts = new RectF[n];
        for (int i = 0; i < n; i++) {
            Bitmap b = crops.get(i);
            float left = padH + i * cellW;
            float dw = b.getWidth() * innerH / b.getHeight();
            float dx = left + (cellW - dw) / 2f;
            dsts[i] = new RectF(dx, padV, dx + dw, padV + innerH);
        }
        clipPath.reset();
        clipPath.addRoundRect(bgRect, corner, corner, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clipPath);
        for (int i = 0; i < n; i++) {
            canvas.drawBitmap(crops.get(i), null, dsts[i], bmpPaint);
        }
        /* 分隔线画在相邻两个箭头之间的正中，避免贴到某一侧箭头 */
        for (int i = 0; i < n - 1; i++) {
            float cx = (dsts[i].right + dsts[i + 1].left) / 2f;
            canvas.drawLine(cx, segTop, cx, segBottom, linePaint);
        }
        canvas.restore();
    }

    /**
     * 箭头内容的外接矩形：按“列连通块”取像素最多的那一块，
     * 自动排除 hh 位图右边缘自带的那条分隔细线（像素数很少）。
     */
    private static Rect contentBounds(Bitmap b) {
        int w = b.getWidth();
        int h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        int[] colCount = new int[w];
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                if (((px[row + x] >>> 24) & 0xFF) > 8) {
                    colCount[x]++;
                }
            }
        }
        int bestStart = -1;
        int bestEnd = -1;
        int bestMass = -1;
        int start = -1;
        for (int x = 0; x <= w; x++) {
            boolean occupied = x < w && colCount[x] > 1;
            if (occupied) {
                if (start < 0) {
                    start = x;
                }
            } else if (start >= 0) {
                int mass = 0;
                for (int i = start; i < x; i++) {
                    mass += colCount[i];
                }
                if (mass > bestMass) {
                    bestMass = mass;
                    bestStart = start;
                    bestEnd = x - 1;
                }
                start = -1;
            }
        }
        if (bestStart < 0) {
            return null;
        }
        int minY = h;
        int maxY = -1;
        for (int x = bestStart; x <= bestEnd; x++) {
            for (int y = 0; y < h; y++) {
                if (((px[y * w + x] >>> 24) & 0xFF) > 8) {
                    if (y < minY) {
                        minY = y;
                    }
                    if (y > maxY) {
                        maxY = y;
                    }
                }
            }
        }
        if (maxY < minY) {
            return null;
        }
        return new Rect(bestStart, minY, bestEnd + 1, maxY + 1);
    }
}
