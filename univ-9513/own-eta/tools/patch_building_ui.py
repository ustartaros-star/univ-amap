import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# 1) EtaBootstrap
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = io.open(p, encoding='utf-8', newline='').read()
old = '''        int[] facRow0 = SapaFacilities.get(sapaName);
        int[] facRow1 = SapaFacilities.get(nextSapaName);'''
new = '''        SapaFacilities.SapaInfo facInfo0 = SapaFacilities.getInfo(sapaName);
        SapaFacilities.SapaInfo facInfo1 = SapaFacilities.getInfo(nextSapaName);
        int[] facRow0 = facInfo0 == null ? null : facInfo0.fac;
        int[] facRow1 = facInfo1 == null ? null : facInfo1.fac;
        boolean buildRow0 = facInfo0 != null && facInfo0.building;
        boolean buildRow1 = facInfo1 != null && facInfo1.building;'''
assert old in s, 'bootstrap get not found'
s = s.replace(old, new, 1)
old2 = '''                facRow0, facRow1);'''
new2 = '''                facRow0, facRow1, buildRow0, buildRow1);'''
assert old2 in s, 'update call not found'
s = s.replace(old2, new2, 1)
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('bootstrap ok')

# 2) ServiceAreaOverlay
p = os.path.join(own, 'src', 'com', 'dsheta', 'ServiceAreaOverlay.java')
s = io.open(p, encoding='utf-8', newline='').read()
s = s.replace('    private static String layoutKey = "";',
              '    private static String layoutKey = "";\n    private static boolean build1;\n    private static boolean build2;', 1)
old = '''    static void update(Context appCtx, String n1, String d1, String n2, String d2,
                       int[] facilities1, int[] facilities2) {'''
new = '''    static void update(Context appCtx, String n1, String d1, String n2, String d2,
                       int[] facilities1, int[] facilities2) {
        update(appCtx, n1, d1, n2, d2, facilities1, facilities2, false, false);
    }

    static void update(Context appCtx, String n1, String d1, String n2, String d2,
                       int[] facilities1, int[] facilities2,
                       boolean building1, boolean building2) {'''
assert old in s, 'overlay update not found'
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

# 3) ServiceAreaView: setData 接收 building 标记并驱动角标
p = os.path.join(own, 'src', 'com', 'dsheta', 'ServiceAreaView.java')
s = io.open(p, encoding='utf-8', newline='').read()
old = '''    void setData(String n1, String d1, String n2, String d2,
                 int[] facilities1, int[] facilities2) {'''
new = '''    void setData(String n1, String d1, String n2, String d2,
                 int[] facilities1, int[] facilities2) {
        setData(n1, d1, n2, d2, facilities1, facilities2, false, false);
    }

    private boolean b1;
    private boolean b2;

    void setData(String n1, String d1, String n2, String d2,
                 int[] facilities1, int[] facilities2,
                 boolean building1, boolean building2) {'''
assert old in s, 'view setData not found'
s = s.replace(old, new, 1)
s = s.replace('''        fac1 = f1;
        fac2 = f2;''', '''        fac1 = f1;
        fac2 = f2;
        b1 = building1;
        b2 = building2;''', 1)
s = s.replace('''        String sig = a + "|" + b + "|" + facSig(f1) + "|" + facSig(f2);''',
              '''        String sig = a + "|" + b + "|" + facSig(f1) + "|" + facSig(f2)
                + "|" + building1 + building2;''', 1)
# drawRow 使用 b1/b2，而不是名字启发
s = s.replace('''        boolean building = name.length() <= 3 && name.contains("服务区");''',
              '''        boolean building = (name.equals(name1) && b1) || (name.equals(name2) && b2);''', 1)
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('view ok')
