package com.dsheta;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * 超速红边呼吸光（副屏镜像用，v2）。
 *
 * 主屏效果实测：整屏淡红罩 + 四周更浓的红色渐变 + 呼吸脉动。
 * 这里按同样观感实现：
 *  - 全屏淡红（透明度随呼吸 0..0.22）
 *  - 四边渐变（透明度最高 0.8，向内侧 26% 屏高范围渐隐）
 *  - 四角额外光晕
 * 呼吸周期约 1.3s；cameraType=2（超速20%+）比 type=1 更浓。
 */
public final class RedEdgeView extends View {

    private static final int BREATH_MS = 1300;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private boolean running = false;
    private long startMs = 0L;
    private float intensity = 0.55f;   /* type1:0.55, type2:1.0 */
    private int color = 0xFFFF2D2D;

    public RedEdgeView(Context context) {
        super(context);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        fillPaint.setStyle(Paint.Style.FILL);
        edgePaint.setStyle(Paint.Style.FILL);
        cornerPaint.setStyle(Paint.Style.FILL);
    }

    public void setIntensity(int cameraType) {
        intensity = cameraType >= 2 ? 1.0f : 0.55f;
        color = cameraType >= 2 ? 0xFFFF1E1E : 0xFFFF5A4A;
        invalidate();
    }

    public void startBreath() {
        if (!running) {
            running = true;
            startMs = SystemClock.uptimeMillis();
            invalidate();
        }
    }

    public void stopBreath() {
        running = false;
        startMs = 0L;
        invalidate();
    }

    public float breathPhase() {
        if (!running) {
            return 0f;
        }
        long dt = (SystemClock.uptimeMillis() - startMs) % BREATH_MS;
        float p = dt / (float) BREATH_MS;
        return (float) (0.5 - 0.5 * Math.cos(p * Math.PI * 2.0));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!running) {
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float phase = breathPhase();
        float base = intensity * (0.30f + 0.70f * phase);
        int cr = Color.red(color);
        int cg = Color.green(color);
        int cb = Color.blue(color);

        /* 1) 全屏淡红罩（主屏也是整屏泛红） */
        int aFill = (int) (255f * 0.16f * base);
        fillPaint.setShader(null);
        fillPaint.setColor(Color.argb(aFill, cr, cg, cb));
        canvas.drawRect(0, 0, w, h, fillPaint);

        /* 2) 四边渐变 */
        float thick = Math.min(w, h) * 0.13f;   /* 实测主屏边缘渐变约 100px（720p），保持同厚度 */
        int aEdge = (int) (255f * 0.55f * base);
        int aMid = (int) (aEdge * 0.45f);
        int aZero = Color.argb(0, cr, cg, cb);
        int cEdge = Color.argb(aEdge, cr, cg, cb);
        int cMid = Color.argb(aMid, cr, cg, cb);

        edgePaint.setShader(new LinearGradient(0, 0, 0, thick,
                new int[]{cEdge, cMid, aZero}, new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, thick, edgePaint);
        edgePaint.setShader(new LinearGradient(0, h - thick, 0, h,
                new int[]{aZero, cMid, cEdge}, new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, h - thick, w, h, edgePaint);

        edgePaint.setShader(new LinearGradient(0, 0, thick, 0,
                new int[]{cEdge, cMid, aZero}, new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, thick, h, edgePaint);
        edgePaint.setShader(new LinearGradient(w - thick, 0, w, 0,
                new int[]{aZero, cMid, cEdge}, new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(w - thick, 0, w, h, edgePaint);

        /* 3) 四角光晕 */
        int aCorner = (int) (aEdge * 0.45f);
        int cCorner = Color.argb(aCorner, cr, cg, cb);
        float r = thick * 0.90f;
        cornerPaint.setShader(new RadialGradient(0, 0, r,
                new int[]{cCorner, aZero}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(0, 0, r, cornerPaint);
        cornerPaint.setShader(new RadialGradient(w, 0, r,
                new int[]{cCorner, aZero}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(w, 0, r, cornerPaint);
        cornerPaint.setShader(new RadialGradient(0, h, r,
                new int[]{cCorner, aZero}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(0, h, r, cornerPaint);
        cornerPaint.setShader(new RadialGradient(w, h, r,
                new int[]{cCorner, aZero}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(w, h, r, cornerPaint);

        postInvalidateOnAnimation();
    }
}
