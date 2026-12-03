import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
path = os.path.join(own, 'work', 'feiping', 'smali', 'oc.smali')
if not os.path.exists(path):
    sys.exit('oc.smali not found')

s = io.open(path, encoding='utf-8', newline='').read()
if 'GuideBridge;->onOoInstance' in s:
    print('oc.c hook already patched')
    sys.exit(0)

sig = '.method public c(Lec;)V'
i = s.find(sig)
if i < 0:
    sys.exit('oc.c not found')
j = s.find('.locals', i)
nl = s.find('\n', j)
if j < 0 or nl < 0:
    sys.exit('.locals not found in oc.c')
hook = '\n    invoke-static {p1}, Lcom/dsheta/GuideBridge;->onOoInstance(Ljava/lang/Object;)V'
s = s[:nl + 1] + hook + s[nl + 1:]
io.open(path, 'w', encoding='utf-8', newline='').write(s)
print('oc.c hook inserted (per-second message dispatch)')
