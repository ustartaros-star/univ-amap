import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# 1) SapaFacilities: 有设施时在最前面加品牌图标 id=4
p = os.path.join(own, 'src', 'com', 'dsheta', 'SapaFacilities.java')
s = io.open(p, encoding='utf-8').read()
old = '''            List<Integer> list = new ArrayList<>();
            if (wc) {'''
new = '''            List<Integer> list = new ArrayList<>();
            boolean anyFac = wc || dining || repair || shop;
            if (anyFac) {
                list.add(4);
            }
            if (wc) {'''
if old in s and 'list.add(4);' not in s:
    s = s.replace(old, new, 1)
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('brand id added')
else:
    print('brand id already')

# 2) ServiceAreaView: 画品牌圆 + 首字
p = os.path.join(own, 'src', 'com', 'dsheta', 'ServiceAreaView.java')
s = io.open(p, encoding='utf-8').read()
if 'brandCircle' not in s:
    s = s.replace('    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);',
                  '    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);\n'
                  '    private final Paint brandCircle = new Paint(Paint.ANTI_ALIAS_FLAG);\n'
                  '    private final TextPaint brandText = new TextPaint(Paint.ANTI_ALIAS_FLAG);', 1)
    s = s.replace('        iconPaint.setFilterBitmap(true);',
                  '        iconPaint.setFilterBitmap(true);\n'
                  '        brandCircle.setColor(0xFFFFFFFF);\n'
                  '        brandText.setColor(0xFF14684A);\n'
                  '        brandText.setTextAlign(Paint.Align.CENTER);\n'
                  '        brandText.setFakeBoldText(true);', 1)
    s = s.replace('        badgePaint.setTextSize(dp(9.5f * scale));',
                  '        badgePaint.setTextSize(dp(9.5f * scale));\n'
                  '        brandText.setTextSize(dp(9f * scale));', 1)
    # 在图标循环里处理 id==4
    s = s.replace('''            for (int v : fac) {
                Bitmap bm = icon(v);
                if (bm == null) {
                    continue;
                }''','''            for (int v : fac) {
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
                }''', 1)
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('brand draw added')
else:
    print('brand draw already')
