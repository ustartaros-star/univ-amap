import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'src', 'com', 'dsheta', 'NavCardView.java')
s = io.open(p, encoding='utf-8', newline='').read()

if 'setColors' in s:
    print('NavCardView already patched')
    raise SystemExit(0)

# 1) 字段
anchor = '    private float scale = 1f;'
add = (anchor + '\n'
       '    private int fgColor = Color.WHITE;\n'
       '    private int bgColor = Color.argb(238, 4, 4, 6);\n'
       '    private final Paint iconPaint = new Paint(Paint.FILTER_BITMAP_FLAG);')
assert anchor in s
s = s.replace(anchor, add, 1)

# 2) 构造函数颜色
s = s.replace('        bg.setColor(Color.argb(238, 4, 4, 6));',
              '        bg.setColor(bgColor);')
s = s.replace('        pDist.setColor(Color.WHITE);',
              '        pDist.setColor(fgColor);')
s = s.replace('        pRoad.setColor(Color.WHITE);',
              '        pRoad.setColor(fgColor);')
s = s.replace('        pNext.setColor(Color.argb(238, 255, 255, 255));',
              '        pNext.setColor(fgColor);')

# 3) setColors
anchor2 = '    void setData(String dist, String road, String nextDist, String nextRoad) {'
add2 = ('    /** 调参：前景色（文字+图标着色）与背景色。 */\n'
        '    void setColors(int fg, int bgValue) {\n'
        '        if (fg == fgColor && bgValue == bgColor) {\n'
        '            return;\n'
        '        }\n'
        '        fgColor = fg;\n'
        '        bgColor = bgValue;\n'
        '        pDist.setColor(fg);\n'
        '        pRoad.setColor(fg);\n'
        '        pNext.setColor(fg);\n'
        '        bg.setColor(bgValue);\n'
        '        if (fg == Color.WHITE) {\n'
        '            iconPaint.setColorFilter(null);\n'
        '        } else {\n'
        '            iconPaint.setColorFilter(new android.graphics.PorterDuffColorFilter(\n'
        '                    fg, android.graphics.PorterDuff.Mode.SRC_IN));\n'
        '        }\n'
        '        invalidate();\n'
        '    }\n\n')
assert anchor2 in s
s = s.replace(anchor2, add2 + anchor2, 1)

# 4) 图标绘制使用 iconPaint（支持着色）
s = s.replace('        canvas.drawBitmap(bm, null, iconRect, null);',
              '        canvas.drawBitmap(bm, null, iconRect, iconPaint);')

io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('NavCardView colors patched')
