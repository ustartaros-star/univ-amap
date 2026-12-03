package com.dsh.cardrelay;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

/**
 * Draws the detected navigation-card region of the mirrored frame.
 * The window itself is resized to the card region, so the view is always
 * 1:1 with the source pixels (no scaling).
 */
public class CardOverlayView extends View {
    private Bitmap frame;
    private final Rect src = new Rect();
    private final Rect dst = new Rect();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);

    public CardOverlayView(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    /** @param region source rectangle inside the mirrored frame */
    public void setFrame(Bitmap bmp, int x, int y, int w, int h) {
        frame = bmp;
        src.set(x, y, x + w, y + h);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (frame == null || src.isEmpty()) return;
        dst.set(0, 0, getWidth(), getHeight());
        canvas.drawBitmap(frame, src, dst, paint);
    }
}
