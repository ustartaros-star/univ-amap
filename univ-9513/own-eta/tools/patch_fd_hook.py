import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
path = os.path.join(own, 'work', 'feiping', 'smali', 'fd.smali')
if not os.path.exists(path):
    sys.exit('fd.smali not found')

s = io.open(path, encoding='utf-8', newline='').read()
if 'GuideBridge;->onSendBroadcast' in s:
    print('fd sender hook already patched')
    sys.exit(0)

sig = '.method public m(Landroid/content/Intent;)V'
i = s.find(sig)
if i < 0:
    sys.exit('fd.m method not found')
j = s.find('.locals', i)
nl = s.find('\n', j)
if j < 0 or nl < 0:
    sys.exit('.locals not found in fd.m')
hook = '\n    invoke-static {p1}, Lcom/dsheta/GuideBridge;->onSendBroadcast(Ljava/lang/Object;)V'
s = s[:nl + 1] + hook + s[nl + 1:]
io.open(path, 'w', encoding='utf-8', newline='').write(s)
print('fd.m sender hook inserted')
