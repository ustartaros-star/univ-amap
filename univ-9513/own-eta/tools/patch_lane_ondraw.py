import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\src\com\dsheta\LaneBarView.java'
s = io.open(p, encoding='utf-8', errors='replace').read()

start = s.index('    @Override\n    protected void onDraw(Canvas canvas) {')
end = s.index('    private static Rect contentBounds(Bitmap b) {')

new_draw = '''    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        bgRect.set(0, 0, w, h);
        bgPaint.setColor(bgColor);
        canvas.drawRoundRect(bgRect, corner, corner, bgPaint);
        if (crops.isEmpty()) {
            return;
        }
        int n = crops.size();
        RectF[] dsts = new RectF[n];
        float[] cellLeft = new float[n];
        for (int i = 0; i < n; i++) {
            Bitmap b = crops.get(i);
            float left = padH + i * cellW;
            float dw = b.getWidth() * innerH / b.getHeight();
            float dx = left + (cellW - dw) / 2f;
            dsts[i] = new RectF(dx, padV, dx + dw, padV + innerH);
            cellLeft[i] = left;
        }
        clipPath.reset();
        clipPath.addRoundRect(bgRect, corner, corner, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clipPath);
        if (highlightIndex >= 0 && highlightIndex < n) {
            cellRect.set(cellLeft[highlightIndex], 0, cellLeft[highlightIndex] + cellW, h);
            gradPaint.setShader(new LinearGradient(cellRect.left, 0, cellRect.right, 0,
                    0xB0FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            canvas.drawRect(cellRect, gradPaint);
        }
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

'''
s = s[:start] + new_draw + s[end:]
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('onDraw replaced')
