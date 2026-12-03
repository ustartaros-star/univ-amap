import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
base = os.path.join(own, 'work', 'feiping', 'smali')

HOOK = ('invoke-static {p1}, Lcom/dsheta/GuideBridge;->onGuideInfo(Ljava/lang/Object;)V')

# 1) oo 构造函数：public constructor <init>(GuideInfoProtocolData)
oo = os.path.join(base, 'oo.smali')
if os.path.exists(oo):
    s = io.open(oo, encoding='utf-8', newline='').read()
    if 'Lcom/dsheta/GuideBridge;' in s:
        print('oo hook already patched')
    else:
        header = ('.method public constructor <init>('
                  'Lcom/autonavi/amapauto/jni/protocol/data/GuideInfoProtocolData;)V')
        i = s.find(header)
        if i < 0:
            sys.exit('oo constructor not found')
        j = s.find('.locals', i)
        nl = s.find('\n', j)
        if j < 0 or nl < 0:
            sys.exit('oo .locals not found')
        s = s[:nl + 1] + '    ' + HOOK + '\n' + s[nl + 1:]
        io.open(oo, 'w', encoding='utf-8', newline='').write(s)
        print('oo constructor hook inserted')

# 2) dispatchGuideInfo 挂钩保留（幂等，若之前已打过则跳过）
path = os.path.join(base, 'com', 'autonavi', 'amapauto', 'jni', 'protocol',
                    'AndroidProtocolExe.smali')
if os.path.exists(path):
    s = io.open(path, encoding='utf-8', newline='').read()
    if 'Lcom/dsheta/GuideBridge;' in s:
        print('dispatchGuideInfo hook already patched')
    else:
        header = ('.method public static dispatchGuideInfo('
                  'Lcom/autonavi/amapauto/jni/protocol/data/GuideInfoProtocolData;)V')
        i = s.find(header)
        if i < 0:
            sys.exit('dispatchGuideInfo method not found')
        j = s.find('.locals', i)
        nl = s.find('\n', j)
        if j < 0 or nl < 0:
            sys.exit('.locals not found')
        hook = ('\n    invoke-static {p0}, Lcom/dsheta/GuideBridge;->onGuideInfo(Ljava/lang/Object;)V')
        s = s[:nl + 1] + hook + s[nl + 1:]
        io.open(path, 'w', encoding='utf-8', newline='').write(s)
        print('dispatchGuideInfo hook inserted')
