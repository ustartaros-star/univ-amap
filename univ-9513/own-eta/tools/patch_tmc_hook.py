# -*- coding: utf-8 -*-
"""给 AndroidProtocolExe.sendTmcSegment 挂 TmcBridge.onTmcSegment（全程路况数据桥）。
用法: python patch_tmc_hook.py [apply|revert]（默认 apply，幂等）
"""
import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'work', 'feiping', 'smali', 'com', 'autonavi', 'amapauto',
                 'jni', 'protocol', 'AndroidProtocolExe.smali')

SIG = ('.method public static sendTmcSegment('
       'Lcom/autonavi/amapauto/jni/protocol/data/TmcSegmentData;)V')
HOOK = '    invoke-static {p0}, Lcom/dsheta/TmcBridge;->onTmcSegment(Ljava/lang/Object;)V'
MARKER = 'Lcom/dsheta/TmcBridge;->onTmcSegment'

mode = sys.argv[1] if len(sys.argv) > 1 else 'apply'

if not os.path.exists(p):
    sys.exit('AndroidProtocolExe.smali not found: %s' % p)

s = io.open(p, encoding='utf-8', newline='').read()

if mode == 'apply':
    if MARKER in s:
        print('tmc hook already applied')
        sys.exit(0)
    i = s.find(SIG)
    if i < 0:
        sys.exit('sendTmcSegment signature not found')
    j = s.find('\n', i + len(SIG))
    if j < 0:
        sys.exit('method body start not found')
    s = s[:j + 1] + HOOK + '\n' + s[j + 1:]
    io.open(p, 'w', encoding='utf-8', newline='').write(s)
    print('sendTmcSegment hook inserted')
else:
    if MARKER not in s:
        print('tmc hook not present')
        sys.exit(0)
    lines = [ln for ln in s.split('\n') if MARKER not in ln]
    io.open(p, 'w', encoding='utf-8', newline='').write('\n'.join(lines))
    print('sendTmcSegment hook removed')
