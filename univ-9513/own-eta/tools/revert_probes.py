import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
base = os.path.join(own, 'work', 'feiping', 'smali')

REMOVE_MARKERS = [
    'GuideBridge;->ping()V',
    'GuideBridge;->pingA()V',
    'GuideBridge;->pingB()V',
    'GuideBridge;->pingC()V',
    'GuideBridge;->pingD()V',
    'GuideBridge;->pingE()V',
    'GuideBridge;->onSendBroadcast',
    'GuideBridge;->onGuideInfo',      # oo.<init> / dispatchGuideInfo 旧挂钩
]
# 注意：保留 oc.smali 里的 onOoInstance 挂钩（取官方图标）
KEEP = {'oc.smali': 'GuideBridge;->onOoInstance'}

changed = 0
for root, dirs, files in os.walk(base):
    for fn in files:
        if not fn.endswith('.smali'):
            continue
        path = os.path.join(root, fn)
        try:
            s = io.open(path, encoding='utf-8', newline='').read()
        except Exception:
            continue
        orig = s
        lines = s.split('\n')
        out = []
        for ln in lines:
            drop = False
            if 'Lcom/dsheta/GuideBridge;' in ln:
                keep = False
                for k, marker in KEEP.items():
                    if fn == k and marker in ln:
                        keep = True
                if not keep:
                    for marker in REMOVE_MARKERS:
                        if marker in ln:
                            drop = True
                            break
                    if not drop and ('->ping' in ln):
                        drop = True
            if not drop:
                out.append(ln)
        s2 = '\n'.join(out)
        if s2 != orig:
            io.open(path, 'w', encoding='utf-8', newline='').write(s2)
            changed += 1
print('cleaned files:', changed)
