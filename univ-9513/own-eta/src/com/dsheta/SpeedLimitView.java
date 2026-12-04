package com.dsheta;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/**
 * 自绘「限速 + 当前道路」卡（固定基准，按调参缩放）。
 *
 * v292：基准改为与高德主屏限速卡一致（1920x720 实测）：
 *   · 卡片高度 = 58px（胶囊圆角 = 高度一半）
 *   · 红圈直径 = 50px（上下左右各内缩 4px），圈线宽 = 4px，圈色 #FF413A
 *   · 数字：常规体，字号 ≈ 22px（圈径的 44%），白底黑字
 *   · 路名：常规体，字号 ≈ 23px（卡片高度的 40%），与红圈间距 16px，右侧留白 18px
 * 所有尺寸只乘调参缩放，不随屏幕 dpi 变化。
 */
final class SpeedLimitView extends View {

    /** 主屏红圈颜色（实测 #FF413A）。 */
    private static final int COLOR_RING = 0xFFFF413A;
    private static final int COLOR_CIRCLE = 0xFFFFFFFF;
    private static final int COLOR_SPEED_TEXT = 0xFF000000;

    /** 基准：卡片高度（主屏 58px） */
    private static final float BASE_H = 58f;
    /** 基准：红圈相对卡片的内缩（主屏 4px；圈径 = 58 - 2*4 = 50） */
    private static final float BASE_INSET = 4f;
    /** 基准：红圈与路名的间距（主屏 16px） */
    private static final float BASE_GAP = 16f;
    /** 基准：卡片右侧留白（主屏 18px） */
    private static final float BASE_PAD_RIGHT = 18f;
    /** 基准：路名字号 / 卡片高度（主屏 ≈ 0.47；58px 卡高 → 27px 字，字高约 25px） */
    private static final float ROAD_SIZE_RATIO = 0.47f;
    /** 基准：数字字号 / 红圈直径（主屏 ≈ 0.50；50px 圈 → 25px 字，字高约 16px） */
    private static final float SPEED_SIZE_RATIO = 0.50f;
    /** 基准：圈线宽 / 红圈直径（主屏 4/50 = 0.08） */
    private static final float RING_RATIO = 0.08f;

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint pSpeed = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint pRoad = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private int speed = 0;
    private String road = "";
    private float scale = 1f;
    private int fgColor = Color.WHITE;
    private int bgColor = 0xFF000000;
    private float drawnRoadSize = 0f;
    private float drawnRoadWidth = 0f;

    SpeedLimitView(Context c) {
        super(c);
        bg.setColor(bgColor);
        circlePaint.setColor(COLOR_CIRCLE);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(COLOR_RING);
        /* v292：主屏限速数字是常规体（不是粗体） */
        pSpeed.setColor(COLOR_SPEED_TEXT);
        pSpeed.setFakeBoldText(false);
        pSpeed.setTextAlign(Paint.Align.CENTER);
        pRoad.setColor(fgColor);
        pRoad.setFakeBoldText(false);
        pRoad.setTextAlign(Paint.Align.LEFT);
        applySizes();
    }

    /** 基准像素：只乘调参缩放，不乘 density。 */
    private float u(float px) {
        return px * scale;
    }

    private float cardH() {
        return u(BASE_H);
    }

    /** 红圈相对卡片的内缩。 */
    private float inset() {
        return u(BASE_INSET);
    }

    /** 红圈直径 = 卡片高度 - 2*内缩（主屏 50 / 58）。 */
    private float circleD() {
        return Math.max(1f, cardH() - inset() * 2f);
    }

    private float gap() {
        return u(BASE_GAP);
    }

    private float padRight() {
        return u(BASE_PAD_RIGHT);
    }

    private void applySizes() {
        ring.setStrokeWidth(Math.max(2f, circleD() * RING_RATIO));
    }

    void setScale(float s) {
        float ns = Math.max(0.4f, Math.min(3.0f, s));
        if (Math.abs(ns - scale) < 0.001f) {
            return;
        }
        scale = ns;
        applySizes();
        requestLayout();
        invalidate();
    }

    /** 调参：前景色只作用于路名文字；限速红圈（白底红圈黑字）颜色固定不变。 */
    void setColors(int fg, int bgValue) {
        if (fg == fgColor && bgValue == bgColor) {
            return;
        }
        fgColor = fg;
        bgColor = bgValue;
        pRoad.setColor(fg);
        bg.setColor(bgValue);
        invalidate();
    }

    /** 去掉零宽/不可见字符再 trim。 */
    private static String normalizeRoad(String in) {
        if (in == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(in.length());
        for (int i = 0; i < in.length(); i++) {
            char c = in.charAt(i);
            boolean invisible = (c == '\u200B' || c == '\u200C' || c == '\u200D'
                    || c == '\uFEFF' || c == '\u00A0' || c == '\u3000'
                    || (c >= '\u2000' && c <= '\u200F'));
            if (invisible) {
                continue;
            }
            sb.append(c);
        }
        return sb.toString().trim();
    }

    void setData(int speedLimit, String roadName) {
        int sp = (speedLimit > 0 && speedLimit < 400) ? speedLimit : 0;
        String rd = normalizeRoad(roadName);
        if (sp == speed && rd.equals(road)) {
            return;
        }
        speed = sp;
        road = rd;
        requestLayout();
        if (getParent() instanceof View) {
            ((View) getParent()).requestLayout();
        }
        invalidate();
    }

    private boolean hasSpeed() {
        return speed > 0;
    }

    /** 路名字号 = 卡片高度 * 0.40（主屏实测 ≈ 23px / 58px）。 */
    private float baseRoadSize() {
        return Math.max(1f, cardH() * ROAD_SIZE_RATIO);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float h = cardH();
        float circle = hasSpeed() ? circleD() : 0f;
        float left = hasSpeed() ? inset() : padRight();
        float gh = (hasSpeed() && road.length() > 0) ? gap() : 0f;
        float size = baseRoadSize();
        float roadW = 0f;
        pRoad.setTextSize(size);
        if (road.length() > 0) {
            roadW = pRoad.measureText(road);
        }
        /* 超长路名：先缩字号（最低 55%），仍超宽则封顶 */
        float maxTextW = u(900f) - left - padRight() - circle - gh;
        if (road.length() > 0 && roadW > maxTextW && maxTextW > 0) {
            float floor = size * 0.55f;
            while (roadW > maxTextW && size > floor) {
                size -= 1f;
                pRoad.setTextSize(size);
                roadW = pRoad.measureText(road);
            }
        }
        drawnRoadSize = size;
        drawnRoadWidth = roadW;
        float total = left + circle + gh + roadW + padRight();
        int w = Math.max((int) Math.ceil(h), (int) Math.ceil(total));
        int hh = (int) Math.ceil(h);
        setMeasuredDimension(w, hh);
        try {
            android.util.Log.w("DshEta", "speedcard measure w=" + w + " h=" + hh
                    + " density=" + getResources().getDisplayMetrics().density
                    + " scale=" + scale + " road=" + road.length()
                    + " circle=" + (int) circle + " text=" + (int) size);
        } catch (Throwable ignore) {
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float h = getHeight();
        float w = getWidth();
        if (h <= 0 || w <= 0) {
            return;
        }
        float radius = h / 2f;   /* 胶囊圆角 = 高度一半（与主屏一致） */
        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, radius, radius, bg);

        float x = hasSpeed() ? inset() : padRight();
        if (hasSpeed()) {
            float d = circleD();             /* 主屏：圈径 50 / 卡高 58 */
            float cy = h / 2f;
            float ccx = x + d / 2f;
            canvas.drawCircle(ccx, cy, d / 2f, circlePaint);
            canvas.drawCircle(ccx, cy, d / 2f - ring.getStrokeWidth() / 2f, ring);
            float numSize = d * SPEED_SIZE_RATIO;   /* 主屏 ≈ 22px / 50px */
            pSpeed.setTextSize(numSize);
            float tw = pSpeed.measureText(String.valueOf(speed));
            float maxW = d * 0.66f;
            if (tw > maxW) {
                numSize = numSize * maxW / tw;
                pSpeed.setTextSize(numSize);
            }
            Paint.FontMetrics fm = pSpeed.getFontMetrics();
            float baseY = cy - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(String.valueOf(speed), ccx, baseY, pSpeed);
            x += d + gap();
        }
        if (road.length() > 0) {
            float size = drawnRoadSize > 0 ? drawnRoadSize : baseRoadSize();
            pRoad.setTextSize(size);
            String draw = road;
            float avail = w - x - padRight();
            float adv = pRoad.measureText(draw);
            if (adv > avail && avail > 0) {
                CharSequence cs = TextUtils.ellipsize(draw, pRoad, avail,
                        TextUtils.TruncateAt.END);
                draw = cs == null ? "" : cs.toString();
            }
            Paint.FontMetrics fm = pRoad.getFontMetrics();
            float baseY = h / 2f - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(draw, x, baseY, pRoad);
        }
    }
}
