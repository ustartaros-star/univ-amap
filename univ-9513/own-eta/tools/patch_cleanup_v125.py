import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def rd(p):
    return io.open(p, encoding='utf-8').read()


def wr(p, s):
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)


# ---- 1. SapaFacilities：缓存/重试表设上限 ----
p = os.path.join(own, 'src', 'com', 'dsheta', 'SapaFacilities.java')
s = rd(p)
if 'MAX_CACHE' not in s:
    s = s.replace('    private static final Map<String, SapaInfo> CACHE = new HashMap<>();',
                  '    private static final int MAX_CACHE = 24;\n'
                  '    private static final Map<String, SapaInfo> CACHE = new java.util.LinkedHashMap<String, SapaInfo>(16, 0.75f, true) {\n'
                  '        @Override\n'
                  '        protected boolean removeEldestEntry(Map.Entry<String, SapaInfo> eldest) {\n'
                  '            return size() > MAX_CACHE;\n'
                  '        }\n'
                  '    };', 1)
    s = s.replace('    private static final Map<String, Long> LAST_TRY = new HashMap<>();',
                  '    private static final Map<String, Long> LAST_TRY = new java.util.LinkedHashMap<String, Long>(16, 0.75f, true) {\n'
                  '        @Override\n'
                  '        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {\n'
                  '            return size() > MAX_CACHE;\n'
                  '        }\n'
                  '    };', 1)
    wr(p, s)
    print('sapa cache bounded')

# ---- 2. ServiceAreaView：建设中角标宽度按文字计算 ----
p = os.path.join(own, 'src', 'com', 'dsheta', 'ServiceAreaView.java')
s = rd(p)
if 'badgeTextW' not in s:
    s = s.replace('        boolean building = (b1 && name.equals(name1)) || (b2 && name.equals(name2));\n'
                  '        float badgeW = building ? dp(30f * scale) : 0f;',
                  '        boolean building = (b1 && name.equals(name1)) || (b2 && name.equals(name2));\n'
                  '        float badgeTextW = badgePaint.measureText("建设中");\n'
                  '        float badgeW = building ? (badgeTextW + dp(8f * scale)) : 0f;', 1)
    s = s.replace('            float bw = Math.max(badgeW, badgePaint.measureText("建设中") + dp(8f * scale));',
                  '            float bw = badgeW;', 1)
    wr(p, s)
    print('badge width fixed')

# ---- 3. ServiceAreaOverlay：预编译 Pattern ----
p = os.path.join(own, 'src', 'com', 'dsheta', 'ServiceAreaOverlay.java')
s = rd(p)
if 'DIST_RE' not in s:
    s = s.replace('    private static String normDist(String d) {',
                  '    private static final java.util.regex.Pattern DIST_RE =\n'
                  '            java.util.regex.Pattern.compile("^(\\\\d+(?:\\\\.\\\\d+)?)公里$");\n\n'
                  '    private static String normDist(String d) {', 1)
    s = s.replace('''        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(\\d+(?:\\.\\d+)?)公里$").matcher(d);''',
                  '        java.util.regex.Matcher m = DIST_RE.matcher(d);', 1)
    wr(p, s)
    print('pattern precompiled')

# ---- 4. EtaBootstrap：删除死代码 onProtocolJson / dumpExtras ----
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = rd(p)
m = re.search(r'\n    /\*\* 协议通道回调.*?\n    \}\n', s, re.S)
if m:
    s = s[:m.start()] + '\n' + s[m.end():]
    print('onProtocolJson removed')
m2 = re.search(r'\n    private static long lastExtraDump = 0L;\n', s)
if m2:
    s = s[:m2.start()] + '\n' + s[m2.end():]
    print('lastExtraDump field removed')
m3 = re.search(r'\n    private static void dumpExtras\(android\.content\.Intent intent\) \{.*?\n    \}\n', s, re.S)
if m3:
    s = s[:m3.start()] + '\n' + s[m3.end():]
    print('dumpExtras removed')
for dead in ('    private static final Object PROTO_LOCK = new Object();\n',
             '    private static long lastProtoAt = 0L;\n'):
    if dead in s:
        s = s.replace(dead, '', 1)
        print('dead field removed:', dead.strip()[:40])
wr(p, s)
