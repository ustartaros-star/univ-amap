package com.dsheta;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/**
 * 自绘「服务区预告」卡（与主屏样式一致：绿底白字两行）：
 *   第一行：前方第一个服务区 + 距离（设施图标在名称下方）
 *   第二行：再下一个服务区 + 距离（有数据才显示，中间分隔线）
 * 无服务区数据时整卡隐藏。
 *
 * 设施图标：官方 ASVG 矢量图标（离线渲染为 PNG 资源，asset dsh_icons/fac_*.png），
 * 图标 id 来自引擎 convertFacilityType 的输出（HMI 实际使用的图标编号）。
 */
final class ServiceAreaView extends View {

    private static final int COLOR_BG = 0xFF14684A;
    private static final int COLOR_DIVIDER = 0x33FFFFFF;
    private static final int COLOR_TEXT = 0xFFFFFFFF;

    private static Bitmap[] ICONS;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint brandCircle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint brandText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint namePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint distPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint badgePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private float scale = 1f;
    private String name1 = "";
    private String dist1 = "";
    private String name2 = "";
    private String dist2 = "";
    private int[] fac1;
    private int[] fac2;

    ServiceAreaView(Context c) {
        super(c);
        bgPaint.setColor(COLOR_BG);
        linePaint.setColor(COLOR_DIVIDER);
        namePaint.setColor(COLOR_TEXT);
        namePaint.setFakeBoldText(true);
        distPaint.setColor(COLOR_TEXT);
        distPaint.setFakeBoldText(true);
        distPaint.setTextAlign(Paint.Align.RIGHT);
        badgeBgPaint.setColor(0xFF000000);
        badgePaint.setColor(0xFFFF3B30);
        badgePaint.setTextAlign(Paint.Align.CENTER);
        badgePaint.setFakeBoldText(true);
        iconPaint.setFilterBitmap(true);
        brandCircle.setColor(0xFFFFFFFF);
        brandText.setColor(0xFF14684A);
        brandText.setTextAlign(Paint.Align.CENTER);
        brandText.setFakeBoldText(true);
        iconPaint.setAntiAlias(true);
        loadIcons(c);
        applySizes();
    }

    private static synchronized void loadIcons(Context c) {
        if (ICONS != null) {
            return;
        }
        ICONS = new Bitmap[4];
        String[] names = {"fac_0_wc", "fac_1_dining", "fac_2_repair", "fac_3_shop"};
        for (int i = 0; i < names.length; i++) {
            try {
                ICONS[i] = BitmapFactory.decodeStream(
                        c.getAssets().open("dsh_icons/" + names[i] + ".png"));
            } catch (Throwable ignore) {
            }
        }
    }

    private Bitmap icon(int id) {
        if (ICONS == null || id < 0 || id >= ICONS.length) {
            return null;
        }
        return ICONS[id];
    }

    float dp(float v) {
        return RefScale.px(v);
    }

    private void applySizes() {
        namePaint.setTextSize(dp(13f * scale));
        distPaint.setTextSize(dp(13.5f * scale));
        badgePaint.setTextSize(dp(9.5f * scale));
        brandText.setTextSize(dp(9f * scale));
    }

    void setStyle(int fg, int bg, int alpha) {
        int fgc = 0xFF000000 | (fg & 0x00FFFFFF);
        int bgc = 0xFF000000 | (bg & 0x00FFFFFF);
        if (bgPaint.getColor() != bgc) {
            bgPaint.setColor(bgc);
        }
        namePaint.setColor(fgc);
        distPaint.setColor(fgc);
        setAlpha(Math.max(0, Math.min(255, alpha)));
        invalidate();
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

    void setData(String n1, String d1, String n2, String d2,
                 int[] facilities1, int[] facilities2) {
        setData(n1, d1, n2, d2, facilities1, facilities2, false, false);
    }

    private boolean b1;
    private boolean b2;

    void setData(String n1, String d1, String n2, String d2,
                 int[] facilities1, int[] facilities2,
                 boolean building1, boolean building2) {
        String a = n1 == null ? "" : n1.trim();
        String da = d1 == null ? "" : d1.trim();
        String b = n2 == null ? "" : n2.trim();
        String db = d2 == null ? "" : d2.trim();
        // 主屏只在第一行显示设施图标，第二行不显示
        int[] f1 = facilities1;
        int[] f2 = null;
        // 布局签名：只包含影响尺寸的因素（名称、设施、是否为空）
        String sig = a + "|" + b + "|" + facSig(f1) + "|" + facSig(f2)
                + "|" + building1 + building2;
        boolean layoutDirty = !sig.equals(layoutSig);
        boolean textDirty = !a.equals(name1) || !da.equals(dist1)
                || !b.equals(name2) || !db.equals(dist2);
        name1 = a;
        dist1 = da;
        name2 = b;
        dist2 = db;
        fac1 = f1;
        fac2 = f2;
        b1 = building1;
        b2 = building2;
        if (layoutDirty) {
            layoutSig = sig;
            requestLayout();
            if (getParent() instanceof View) {
                ((View) getParent()).requestLayout();
            }
            invalidate();
        } else if (textDirty) {
            invalidate();
        }
    }

    private String facSig(int[] f) {
        if (f == null || f.length == 0) {
            return "-";
        }
        StringBuilder sb = new StringBuilder();
        for (int v : f) {
            sb.append(v).append(',');
        }
        return sb.toString();
    }

    private String layoutSig = "";

    private boolean lastFac1 = false;
    private boolean lastFac2 = false;

    private boolean sameFac(int[] f) {
        // 简单比较：保留上次图标集合指纹
        return false;
    }

    private boolean hasRow1() {
        return name1.length() > 0;
    }

    private boolean hasRow2() {
        return name2.length() > 0;
    }

    private float lineH() {
        return dp(30f * scale);
    }

    private float iconRowH() {
        return dp(17f * scale);
    }

    private float iconSize() {
        return dp(13f * scale);
    }

    private float iconGap() {
        return dp(3f * scale);
    }

    private float padH() {
        return dp(10f * scale);
    }

    private float padV() {
        return dp(7f * scale);
    }

    private float rowH(int[] fac, int count) {
        float h = lineH();
        if (count > 0) {
            h += iconRowH();
        }
        return h;
    }

    private int rowCount(int[] fac) {
        if (fac == null) {
            return 0;
        }
        int n = 0;
        for (int v : fac) {
            if (icon(v) != null) {
                n++;
            }
        }
        return n;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int rows = (hasRow1() ? 1 : 0) + (hasRow2() ? 1 : 0);
        if (rows == 0) {
            setMeasuredDimension(1, 1);
            return;
        }
        int n1 = rowCount(fac1);
        int n2 = rowCount(fac2);
        float h = padV() * 2;
        if (hasRow1()) {
            h += rowH(fac1, n1);
        }
        if (hasRow2()) {
            h += dp(1.5f * scale) + rowH(fac2, n2);
        }
        int w = (int) (padH() * 2 + dp(200f * scale));
        setMeasuredDimension(w, (int) (h + 0.5f));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 1 || h <= 1 || (!hasRow1() && !hasRow2())) {
            return;
        }
        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, dp(8f * scale), dp(8f * scale), bgPaint);

        float padHv = padH();
        float padVv = padV();
        Paint.FontMetrics fm = namePaint.getFontMetrics();
        float y = padVv;

        if (hasRow1()) {
            float rh = rowH(fac1, rowCount(fac1));
            drawRow(canvas, name1, dist1, fac1, padHv, y, rh, w, fm);
            y += rh;
        }
        if (hasRow2()) {
            linePaint.setStrokeWidth(Math.max(1f, dp(1f * scale)));
            canvas.drawLine(padHv, y + dp(0.75f * scale), w - padHv, y + dp(0.75f * scale),
                    linePaint);
            y += dp(1.5f * scale);
            float rh = rowH(fac2, rowCount(fac2));
            drawRow(canvas, name2, dist2, fac2, padHv, y, rh, w, fm);
        }
    }

    private void drawRow(Canvas canvas, String name, String dist, int[] fac,
                         float padHv, float top, float rh, int w, Paint.FontMetrics fm) {
        float lineHv = lineH();
        float baseY = top + lineHv / 2f - (fm.ascent + fm.descent) / 2f;
        boolean building = (b1 && name.equals(name1)) || (b2 && name.equals(name2));
        float badgeTextW = badgePaint.measureText("建设中");
        float badgeW = building ? (badgeTextW + dp(8f * scale)) : 0f;
        float badgeH = dp(13f * scale);
        float distW = dist.length() > 0 ? distPaint.measureText(dist) : 0f;
        float maxName = Math.max(0f, w - padHv * 2 - distW - dp(6f * scale) - badgeW);
        String n = name;
        if (namePaint.measureText(n) > maxName) {
            n = TextUtils.ellipsize(name, namePaint, maxName, TextUtils.TruncateAt.END).toString();
        }
        canvas.drawText(n, padHv, baseY, namePaint);
        if (building) {
            float bw = badgeW;
            float bx = padHv + namePaint.measureText(n) + dp(4f * scale);
            float by = baseY - badgeH + dp(2f * scale);
            rect.set(bx, by, bx + bw, by + badgeH);
            canvas.drawRoundRect(rect, dp(2f * scale), dp(2f * scale), badgeBgPaint);
            canvas.drawText("建设中", bx + bw / 2f, by + badgeH / 2f - (badgePaint.ascent() + badgePaint.descent()) / 2f, badgePaint);
        }
        if (dist.length() > 0) {
            canvas.drawText(dist, w - padHv, baseY, distPaint);
        }
        int cnt = building ? 0 : rowCount(fac);
        if (cnt > 0) {
            float is = iconSize();
            float cy = top + lineHv + iconRowH() / 2f;
            float x = padHv;
            for (int v : fac) {
                if (v == 4) {
                    float r = is / 2f;
                    canvas.drawCircle(x + r, cy, r, brandCircle);
                    String ch = name.length() > 0 ? name.substring(0, 1) : "品";
                    canvas.drawText(ch, x + r, cy - (brandText.ascent() + brandText.descent()) / 2f,
                            brandText);
                    x += is + iconGap();
                    continue;
                }
                Bitmap bm = icon(v);
                if (bm == null) {
                    continue;
                }
                RectF dst = new RectF(x, cy - is / 2f, x + is, cy + is / 2f);
                canvas.drawBitmap(bm, null, dst, iconPaint);
                x += is + iconGap();
            }
        }
    }
}
