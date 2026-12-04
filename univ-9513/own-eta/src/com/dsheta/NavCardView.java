package com.dsheta;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * 自绘「导航卡」（表头），主屏样式：黑底白字、上下两行。
 *   第一行：高德官方转向图标 + 剩余距离 + 下一道路名
 *   第二行：高德官方小图标 + "随后 xxx米"
 * 图标全部来自高德资源（TurnIcons / GuideBridge 在线位图），本类不再自绘任何箭头。
 * 内边距略宽、宽度随内容自适应、可整体缩放。
 */
final class NavCardView extends View {

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pDist = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pRoad = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pNext = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF iconRect = new RectF();

    private String distText = "";
    private String roadText = "";
    private String nextDistText = "";
    private String nextRoadText = "";
    private Bitmap mainIcon;
    private Bitmap nextIcon;
    private Bitmap mainAddIcon;
    private Bitmap nextAddIcon;
    private float scale = 1f;
    private int fgColor = Color.WHITE;
    private int bgColor = Color.argb(238, 4, 4, 6);
    private final Paint iconPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint iconPaintAdd = new Paint(Paint.FILTER_BITMAP_FLAG);

    NavCardView(Context c) {
        super(c);
        bg.setColor(bgColor);
        pDist.setColor(fgColor);
        pDist.setFakeBoldText(true);
        pDist.setAntiAlias(true);
        pRoad.setColor(fgColor);
        pRoad.setAntiAlias(true);
        pNext.setColor(fgColor);
        pNext.setAntiAlias(true);
        applyTextSizes();
        iconPaintAdd.setColorFilter(new android.graphics.PorterDuffColorFilter(
                0xFF8C8C8C, android.graphics.PorterDuff.Mode.SRC_IN));
    }

    private void applyTextSizes() {
        pDist.setTextSize(dp(16f * scale));
        pRoad.setTextSize(dp(12.5f * scale));
        pNext.setTextSize(dp(11.5f * scale));
    }

    float dp(float v) {
        return RefScale.px(v);
    }

    void setScale(float s) {
        float ns = Math.max(0.4f, Math.min(3.0f, s));
        if (Math.abs(ns - scale) < 0.001f) {
            return;
        }
        scale = ns;
        applyTextSizes();
        requestLayout();
        invalidate();
    }

    /** 调参：前景色（文字+图标着色）与背景色。 */
    void setColors(int fg, int bgValue) {
        if (fg == fgColor && bgValue == bgColor) {
            return;
        }
        fgColor = fg;
        bgColor = bgValue;
        pDist.setColor(fg);
        pRoad.setColor(fg);
        pNext.setColor(fg);
        bg.setColor(bgValue);
        if (fg == Color.WHITE) {
            iconPaint.setColorFilter(null);
        } else {
            iconPaint.setColorFilter(new android.graphics.PorterDuffColorFilter(
                    fg, android.graphics.PorterDuff.Mode.SRC_IN));
        }
        invalidate();
    }

    void setData(String dist, String road, String nextDist, String nextRoad) {
        String d = dist == null ? "" : dist.trim();
        String r = road == null ? "" : road.trim();
        String nd = nextDist == null ? "" : nextDist.trim();
        String nr = nextRoad == null ? "" : nextRoad.trim();
        if (!d.equals(distText) || !r.equals(roadText)
                || !nd.equals(nextDistText) || !nr.equals(nextRoadText)) {
            distText = d;
            roadText = r;
            nextDistText = nd;
            nextRoadText = nr;
            requestLayout();
            invalidate();
        }
    }

    /** 第一行官方图标（在线位图优先，否则资源图标）。 */
    void setMainIcon(Bitmap b) {
        if (b == mainIcon) {
            return;
        }
        mainIcon = b;
        requestLayout();
        invalidate();
    }

    /** 第二行官方小图标。 */
    void setNextIcon(Bitmap b) {
        if (b == nextIcon) {
            return;
        }
        nextIcon = b;
        requestLayout();
        invalidate();
    }

    /** 第一行附加（备选）图标：灰色，与主屏"备选方向"一致。 */
    void setMainAddIcon(Bitmap b) {
        if (b == mainAddIcon) {
            return;
        }
        mainAddIcon = b;
        requestLayout();
        invalidate();
    }

    /** 第二行附加（备选）图标：灰色。 */
    void setNextAddIcon(Bitmap b) {
        if (b == nextAddIcon) {
            return;
        }
        nextAddIcon = b;
        requestLayout();
        invalidate();
    }

    private float hPad() {
        return dp(13f * scale);
    }

    private float vPad() {
        return dp(8f * scale);
    }

    private float iconGap() {
        return dp(10f * scale);
    }

    private float mainIconSize() {
        return dp(34f * scale);
    }

    private float nextIconSize() {
        return dp(17f * scale);
    }

    private float rowGap() {
        return dp(4f * scale);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float hp = hPad();
        float vp = vPad();
        float is = mainIconSize();
        float textW = Math.max(pDist.measureText(distText), pRoad.measureText(roadText));
        float addMainSize = is * 0.82f;
        float addNextSize = nextIconSize() * 1.15f;
        float row1IconW = 0;
        if (mainAddIcon != null) {
            row1IconW += addMainSize + iconGap() * 0.6f;
        }
        if (mainIcon != null) {
            row1IconW += is + iconGap();
        }
        float row1W = row1IconW + textW;

        float row2W = 0;
        if (nextAddIcon != null) {
            row2W += addNextSize + dp(4f * scale);
        }
        if (nextIcon != null) {
            row2W += nextIconSize() + dp(6f * scale);
        }
        row2W += pNext.measureText(nextDistText);
        if (nextRoadText.length() > 0) {
            row2W += dp(6f * scale) + pNext.measureText(nextRoadText);
        }

        float row1H = Math.max(mainIcon != null ? is : 0, dp(33f * scale));
        float row2H = (nextIcon != null || nextAddIcon != null)
                ? Math.max(Math.max(nextIconSize(), addNextSize), pNext.getTextSize())
                : (nextDistText.length() > 0 ? pNext.getTextSize() : 0);
        float totalH = row1H + (row2H > 0 ? rowGap() + row2H : 0);

        int w = (int) (hp * 2 + Math.max(row1W, row2W));
        int h = (int) (vp * 2 + totalH);
        setMeasuredDimension(Math.max((int) dp(110f * scale), w), h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        rect.set(0, 0, getWidth(), getHeight());
        canvas.drawRoundRect(rect, dp(9f * scale), dp(9f * scale), bg);

        float hp = hPad();
        float vp = vPad();
        float is = mainIconSize();
        float row1H = Math.max(mainIcon != null ? is : 0, dp(33f * scale));
        float top = vp;
        float cy1 = top + row1H / 2f;
        float x = hp;

        // ---- 第一行：备选(灰) + 主图标(白) + 距离 + 下一道路名 ----
        if (mainAddIcon != null) {
            float as = is * 0.82f;
            drawIcon(canvas, mainAddIcon, x, cy1 - as / 2f, as, as, iconPaintAdd);
            x += as + iconGap() * 0.6f;
        }
        if (mainIcon != null) {
            drawIcon(canvas, mainIcon, x, cy1 - is / 2f, is, is);
            x += is + iconGap();
        }
        float distSize = pDist.getTextSize();
        float roadSize = pRoad.getTextSize();
        float totalTextH = distSize + dp(3f * scale) + roadSize;
        float textTop = cy1 - totalTextH / 2f;
        canvas.drawText(distText, x, textTop + distSize * 0.95f, pDist);
        if (roadText.length() > 0) {
            canvas.drawText(roadText, x,
                    textTop + distSize + dp(3f * scale) + roadSize * 0.85f, pRoad);
        }

        // ---- 第二行小图标 + 随后 xxx米 ----
        if (nextIcon != null || nextAddIcon != null || nextDistText.length() > 0) {
            float row2Top = top + row1H + rowGap();
            float ns = nextIconSize();
            float as = ns * 1.15f;
            float row2H = (nextIcon != null || nextAddIcon != null)
                    ? Math.max(Math.max(ns, as), pNext.getTextSize())
                    : pNext.getTextSize();
            float cy2 = row2Top + row2H / 2f;
            float x2 = hp;
            if (nextAddIcon != null) {
                drawIcon(canvas, nextAddIcon, x2, cy2 - as / 2f, as, as, iconPaintAdd);
                x2 += as + dp(4f * scale);
            }
            if (nextIcon != null) {
                drawIcon(canvas, nextIcon, x2, cy2 - ns / 2f, ns, ns);
                x2 += ns + dp(6f * scale);
            } else {
                x2 += dp(2f * scale);
            }
            canvas.drawText(nextDistText, x2, cy2 + pNext.getTextSize() / 3f, pNext);
            if (nextRoadText.length() > 0) {
                x2 += pNext.measureText(nextDistText) + dp(6f * scale);
                canvas.drawText(nextRoadText, x2, cy2 + pNext.getTextSize() / 3f, pNext);
            }
        }
    }

    /** 等比缩放绘制图标（保持官方图形比例，不拉伸变形）。 */
    private void drawIcon(Canvas canvas, Bitmap bm, float left, float top,
                          float boxW, float boxH) {
        drawIcon(canvas, bm, left, top, boxW, boxH, iconPaint);
    }

    private void drawIcon(Canvas canvas, Bitmap bm, float left, float top,
                          float boxW, float boxH, Paint paint) {
        if (bm == null || bm.isRecycled()) {
            return;
        }
        float bw = bm.getWidth();
        float bh = bm.getHeight();
        float fit = Math.min(boxW / Math.max(1f, bw), boxH / Math.max(1f, bh));
        float dw = bw * fit;
        float dh = bh * fit;
        float cx = left + boxW / 2f;
        float cy = top + boxH / 2f;
        iconRect.set(cx - dw / 2f, cy - dh / 2f, cx + dw / 2f, cy + dh / 2f);
        canvas.drawBitmap(bm, null, iconRect, paint);
    }
}
