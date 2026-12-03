package com.dsheta;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 我们自绘的 ETA 卡：
 *   灰色半透明圆角底 + 白字「剩余距离·剩余时间」+ 空档 + 白字「预计到达时间」
 * 宽度随文字自适应；整体可按 EtaConfig.scale 缩放（调参 App 控制）。
 */
final class EtaView extends View {

    private static final Pattern HHMM = Pattern.compile("(\\d{1,2})\\s*[:：]\\s*(\\d{2})");

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pMain = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pEta = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private int fgColor = Color.WHITE;
    private int bgColor = Color.argb(155, 62, 62, 62);
    private String mainText = "";
    private String etaText = "";
    private float scale = 1f;

    EtaView(Context c) {
        super(c);
        bg.setColor(bgColor);
        pMain.setColor(fgColor);
        pMain.setFakeBoldText(true);
        pMain.setAntiAlias(true);
        pEta.setColor(fgColor);
        pEta.setFakeBoldText(true);
        pEta.setAntiAlias(true);
        applyTextSizes();
    }

    private void applyTextSizes() {
        pMain.setTextSize(dp(15f * scale));
        pEta.setTextSize(dp(15f * scale));
    }

    float dp(float v) {
        /* v263：基准参考缩放（1920x720@280dpi），不跟随系统 dpi */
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

    /** 调参：前景色（文字）与背景色。 */
    void setColors(int fg, int bgValue) {
        if (fg == fgColor && bgValue == bgColor) {
            return;
        }
        fgColor = fg;
        bgColor = bgValue;
        pMain.setColor(fg);
        pEta.setColor(fg);
        bg.setColor(bgValue);
        invalidate();
    }

    void setData(int remainDis, String etaRaw, String road) {
        String dist = formatDistance(remainDis);
        String time = formatRemainTime(etaRaw);
        StringBuilder sb = new StringBuilder();
        if (dist.length() > 0) {
            sb.append(dist);
        }
        if (time.length() > 0) {
            if (sb.length() > 0) {
                sb.append('·');
            }
            sb.append(time);
        }
        String main = sb.toString();
        String eta = normalizeEta(etaRaw);
        if (!main.equals(mainText) || !eta.equals(etaText)) {
            mainText = main;
            etaText = eta;
            requestLayout();
            invalidate();
        }
    }

    private static String formatDistance(int m) {
        if (m < 0) {
            return "";
        }
        if (m >= 1000) {
            return Math.round(m / 1000.0) + "公里";
        }
        return m + "米";
    }

    /** 由到达时间反推剩余分钟数：ETA - 现在。 */
    private static String formatRemainTime(String etaRaw) {
        if (etaRaw == null || etaRaw.length() == 0) {
            return "";
        }
        Matcher m = HHMM.matcher(etaRaw);
        if (!m.find()) {
            return "";
        }
        int hh;
        int mm;
        try {
            hh = Integer.parseInt(m.group(1));
            mm = Integer.parseInt(m.group(2));
        } catch (Throwable t) {
            return "";
        }
        Calendar now = Calendar.getInstance();
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int etaMin = hh * 60 + mm;
        int diff = etaMin - nowMin;
        if (diff < -12 * 60) {
            diff += 24 * 60;   // 跨天
        }
        if (diff < 0) {
            diff = 0;
        }
        if (diff == 0) {
            return "1分钟内";
        }
        if (diff < 60) {
            return diff + "分钟";
        }
        int h = diff / 60;
        int r = diff % 60;
        if (r == 0) {
            return h + "小时";
        }
        return h + "小时" + r + "分钟";
    }

    private static String normalizeEta(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.length() == 0) {
            return "";
        }
        if (s.startsWith("预计")) {
            s = s.substring(2);
        }
        if (s.indexOf('到') < 0) {
            s = s + "到达";
        }
        return s;
    }

    private float gap() {
        return dp(18f * scale);
    }

    private float pad() {
        return dp(6f * scale);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float pad = pad();
        float gap = gap();
        float mainW = mainText.length() == 0 ? 0 : pMain.measureText(mainText);
        float etaW = etaText.length() == 0 ? 0 : pEta.measureText(etaText);
        float w = pad * 2 + mainW + etaW;
        if (mainW > 0 && etaW > 0) {
            w += gap;
        }
        float textH = Math.max(pMain.getTextSize(), pEta.getTextSize());
        int h = (int) (textH + pad * 2);
        setMeasuredDimension(Math.max((int) dp(70f * scale), (int) w), h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        rect.set(0, 0, getWidth(), getHeight());
        canvas.drawRoundRect(rect, dp(8f * scale), dp(8f * scale), bg);
        float cy = getHeight() / 2f;
        float x = pad();
        if (mainText.length() > 0) {
            canvas.drawText(mainText, x, cy + pMain.getTextSize() / 3f, pMain);
            x += pMain.measureText(mainText) + gap();
        }
        if (etaText.length() > 0) {
            canvas.drawText(etaText, x, cy + pEta.getTextSize() / 3f, pEta);
        }
    }
}
