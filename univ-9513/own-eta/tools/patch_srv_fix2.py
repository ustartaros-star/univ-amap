import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def rd(p):
    return io.open(p, encoding='utf-8').read()


def wr(p, s):
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)


# 1) Overlay：名称变化时清空设施/建设中；距离统一 1 位小数；updatePartial 不改距离
p = os.path.join(own, 'src', 'com', 'dsheta', 'ServiceAreaOverlay.java')
s = rd(p)
s = s.replace('''            if (facilities1 != null) {''', '''            if (!name1.equals(name1Prev) || !name2.equals(name2Prev)) {
                fac1 = null;
                fac2 = null;
                build1 = false;
                build2 = false;
                name1Prev = name1;
                name2Prev = name2;
            }
            if (facilities1 != null) {''', 1)
if 'name1Prev' not in s:
    raise SystemExit('overlay anchor fail')
s = s.replace('    private static boolean build1;', '    private static String name1Prev = "";\n    private static String name2Prev = "";\n    private static boolean build1;', 1)
# 距离规范化：x公里 -> x.x公里
helper = '''
    private static String normDist(String d) {
        if (d == null || d.length() == 0) {
            return "";
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(\\\\d+(?:\\\\.\\\\d+)?)公里$").matcher(d);
        if (m.matches()) {
            try {
                double v = Double.parseDouble(m.group(1));
                return String.format(java.util.Locale.US, "%.1f公里", v);
            } catch (Throwable ignore) {
                return d;
            }
        }
        return d;
    }
'''
s = s.replace('    static void update(Context appCtx, String n1, String d1, String n2, String d2) {', helper + '\n    static void update(Context appCtx, String n1, String d1, String n2, String d2) {', 1)
s = s.replace('''            build1 = building1;''', '''            build1 = building1;''', 1)
# 在赋值处规范化距离
s = s.replace('''            dist1 = d1 == null ? "" : d1.trim();
            dist2 = d2 == null ? "" : d2.trim();''','''            dist1 = normDist(d1 == null ? "" : d1.trim());
            dist2 = normDist(d2 == null ? "" : d2.trim());''', 1)
# updatePartial 不改距离
s = s.replace('''        update(GuideBridge.appCtx,
                a.length() > 0 ? a : name1,
                a.length() > 0 ? d1 : dist1,
                b.length() > 0 ? b : name2,
                b.length() > 0 ? d2 : dist2);''','''        update(GuideBridge.appCtx,
                a.length() > 0 ? a : name1,
                dist1,
                b.length() > 0 ? b : name2,
                dist2);''', 1)
wr(p, s)
print('overlay patched')

# 2) View：距离与名称同基线（主屏是同一行文本基线）
p = os.path.join(own, 'src', 'com', 'dsheta', 'ServiceAreaView.java')
s = rd(p)
s = s.replace('''        if (dist.length() > 0) {
            Paint.FontMetrics dfm = distPaint.getFontMetrics();
            float dBaseY = top + lineHv / 2f - (dfm.ascent + dfm.descent) / 2f;
            canvas.drawText(dist, w - padHv, dBaseY, distPaint);
        }''','''        if (dist.length() > 0) {
            canvas.drawText(dist, w - padHv, baseY, distPaint);
        }''', 1)
wr(p, s)
print('view patched')
