import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# 1) EtaBootstrap: 用正则找 facRow 两行
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = io.open(p, encoding='utf-8', newline='').read()
pat = re.compile(r'[ \t]*int\[\] facRow0 = SapaFacilities\.get\(sapaName\);\r?\n[ \t]*int\[\] facRow1 = SapaFacilities\.get\(nextSapaName\);')
new = ('        SapaFacilities.SapaInfo facInfo0 = SapaFacilities.getInfo(sapaName);\n'
       '        SapaFacilities.SapaInfo facInfo1 = SapaFacilities.getInfo(nextSapaName);\n'
       '        int[] facRow0 = facInfo0 == null ? null : facInfo0.fac;\n'
       '        int[] facRow1 = facInfo1 == null ? null : facInfo1.fac;\n'
       '        boolean buildRow0 = facInfo0 != null && facInfo0.building;\n'
       '        boolean buildRow1 = facInfo1 != null && facInfo1.building;')
s2, n = pat.subn(new, s)
assert n == 1, 'facRow replace n=%d' % n
s2 = re.sub(r'([ \t]*)facRow0, facRow1\);', r'\1facRow0, facRow1, buildRow0, buildRow1);', s2, count=1)
io.open(p, 'w', encoding='utf-8', newline='').write(s2)
print('bootstrap ok')

# 2) Overlay
p = os.path.join(own, 'src', 'com', 'dsheta', 'ServiceAreaOverlay.java')
s = io.open(p, encoding='utf-8', newline='').read()
if 'private static boolean build1;' not in s:
    s = s.replace('    private static String layoutKey = "";',
                  '    private static String layoutKey = "";\n    private static boolean build1;\n    private static boolean build2;', 1)
if 'boolean building1, boolean building2) {' not in s:
    old = ('    static void update(Context appCtx, String n1, String d1, String n2, String d2,\n'
           '                       int[] facilities1, int[] facilities2) {')
    new = ('    static void update(Context appCtx, String n1, String d1, String n2, String d2,\n'
           '                       int[] facilities1, int[] facilities2) {\n'
           '        update(appCtx, n1, d1, n2, d2, facilities1, facilities2, false, false);\n'
           '    }\n\n'
           '    static void update(Context appCtx, String n1, String d1, String n2, String d2,\n'
           '                       int[] facilities1, int[] facilities2,\n'
           '                       boolean building1, boolean building2) {')
    assert old in s, 'overlay update sig not found'
    s = s.replace(old, new, 1)
s = s.replace('''            fac1 = facilities1;
            fac2 = facilities2;''', '''            fac1 = facilities1;
            fac2 = facilities2;
            build1 = building1;
            build2 = building2;''', 1)
s = s.replace('vv.setData(name1, dist1, name2, dist2, fac1, fac2);',
              'vv.setData(name1, dist1, name2, dist2, fac1, fac2, build1, build2);', 1)
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('overlay ok')

# 3) View
p = os.path.join(own, 'src', 'com', 'dsheta', 'ServiceAreaView.java')
s = io.open(p, encoding='utf-8', newline='').read()
if 'private boolean b1;' not in s:
    old = ('    void setData(String n1, String d1, String n2, String d2,\n'
           '                 int[] facilities1, int[] facilities2) {')
    new = ('    void setData(String n1, String d1, String n2, String d2,\n'
           '                 int[] facilities1, int[] facilities2) {\n'
           '        setData(n1, d1, n2, d2, facilities1, facilities2, false, false);\n'
           '    }\n\n'
           '    private boolean b1;\n'
           '    private boolean b2;\n\n'
           '    void setData(String n1, String d1, String n2, String d2,\n'
           '                 int[] facilities1, int[] facilities2,\n'
           '                 boolean building1, boolean building2) {')
    assert old in s, 'view setData not found'
    s = s.replace(old, new, 1)
s = s.replace('''        fac1 = f1;
        fac2 = f2;''', '''        fac1 = f1;
        fac2 = f2;
        b1 = building1;
        b2 = building2;''', 1)
s = s.replace('        String sig = a + "|" + b + "|" + facSig(f1) + "|" + facSig(f2);',
              '        String sig = a + "|" + b + "|" + facSig(f1) + "|" + facSig(f2)\n'
              '                + "|" + building1 + building2;', 1)
s = s.replace('        boolean building = name.length() <= 3 && name.contains("\u670d\u52a1\u533a");',
              '        boolean building = (b1 && name.equals(name1)) || (b2 && name.equals(name2));', 1)
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('view ok')
