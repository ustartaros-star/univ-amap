import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# 1) GuideBridge: 加 ping()（幂等）
gb = os.path.join(own, 'src', 'com', 'dsheta', 'GuideBridge.java')
s = io.open(gb, encoding='utf-8').read()
if 'public static void ping()' not in s:
    anchor = '    /** smali \u6302\u94a9\u5165\u53e3\u3002 */'
    ping = (
        '    /** \u673a\u5236\u9a8c\u8bc1\u7528\uff1a\u7531 Application.attachBaseContext \u7684 smali '
        '\u6302\u94a9\u8c03\u7528\u3002 */\n'
        '    public static void ping() {\n'
        '        Log.w(TAG, "ping from smali hook");\n'
        '    }\n\n'
    )
    if anchor not in s:
        sys.exit('GuideBridge anchor not found')
    s = s.replace(anchor, ping + anchor, 1)
    io.open(gb, 'w', encoding='utf-8').write(s)
    print('ping added to GuideBridge')
else:
    print('ping already present')

# 2) MapApplicationProxy.attachBaseContext 埋钩子（幂等）
base = os.path.join(own, 'work', 'feiping', 'smali', 'com', 'autonavi', 'amapauto', 'app')
path = os.path.join(base, 'MapApplicationProxy.smali')
if not os.path.exists(path):
    sys.exit('MapApplicationProxy.smali not found: ' + path)
t = io.open(path, encoding='utf-8', newline='').read()
if 'GuideBridge;->ping()' in t:
    print('attachBaseContext ping hook already patched')
else:
    header = '.method public attachBaseContext(Landroid/content/Context;)V'
    i = t.find(header)
    if i < 0:
        sys.exit('attachBaseContext not found')
    j = t.find('.locals', i)
    nl = t.find('\n', j)
    if j < 0 or nl < 0:
        sys.exit('.locals not found in attachBaseContext')
    hook = '\n    invoke-static {}, Lcom/dsheta/GuideBridge;->ping()V'
    t = t[:nl + 1] + hook + t[nl + 1:]
    io.open(path, 'w', encoding='utf-8', newline='').write(t)
    print('attachBaseContext ping hook inserted')
