import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
proj = os.path.join(own, 'work', 'feiping')

# 1) 在协议分发入口 v70.a(JsonHeader, String) 注入回调
p = os.path.join(proj, 'smali', 'v70.smali')
s = io.open(p, encoding='utf-8', errors='replace').read()
marker = 'Lcom/dsheta/EtaBootstrap;->onProtocolJson'
if marker not in s:
    m = re.search(r'(\.method public final a\(Lcom/autonavi/amapauto/jni/protocol/data/JsonHeader;Ljava/lang/String;\)V\r?\n(?:[^\n]*\n)*?    \.locals 9\r?\n)', s)
    assert m, 'v70 method head not found'
    inject = m.group(1) + '\n    invoke-static {p2}, Lcom/dsheta/EtaBootstrap;->onProtocolJson(Ljava/lang/String;)V\n'
    s = s[:m.start(1)] + inject + s[m.end(1):]
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('v70 injected')
else:
    print('v70 already injected')

# 2) Java: EtaBootstrap.onProtocolJson（轻量落盘，过滤关键字段）
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = io.open(p, encoding='utf-8').read()
if 'onProtocolJson' not in s:
    method = '''
    /** 协议通道回调（由 smali 注入到协议分发入口）。只记录含设施/服务区关键字的报文。 */
    public static void onProtocolJson(String json) {
        try {
            if (json == null || json.length() < 32) {
                return;
            }
            if (!json.contains("NaviFacility") && !json.contains("childInfos")
                    && !json.contains("labelInfos") && !json.contains("facility")) {
                return;
            }
            Context ctx = GuideBridge.appCtx;
            if (ctx == null) {
                return;
            }
            synchronized (PROTO_LOCK) {
                long now = System.currentTimeMillis();
                if (now - lastProtoAt < 500L) {
                    return;
                }
                lastProtoAt = now;
                java.io.File f = new java.io.File(ctx.getFilesDir(), "dsh_proto.log");
                if (f.length() > 4L * 1024 * 1024) {
                    f.delete();
                }
                java.io.FileWriter w = new java.io.FileWriter(f, true);
                try {
                    w.write("=== " + now + " len=" + json.length() + "\\n");
                    w.write(json);
                    w.write("\\n");
                } finally {
                    w.close();
                }
            }
        } catch (Throwable ignore) {
        }
    }
'''
    # 插在 formatDistance 之前
    idx = s.find('    private static String formatDistance(int m) {')
    assert idx > 0
    s = s[:idx] + method + '\n' + s[idx:]
    # 字段
    s = s.replace('    private static long lastExtraDump = 0L;',
                  '    private static long lastExtraDump = 0L;\n'
                  '    private static final Object PROTO_LOCK = new Object();\n'
                  '    private static long lastProtoAt = 0L;', 1)
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('onProtocolJson added')
else:
    print('onProtocolJson already')
