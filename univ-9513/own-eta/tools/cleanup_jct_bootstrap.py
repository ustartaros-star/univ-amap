import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = io.open(p, encoding='utf-8', newline='').read()
lines = s.split('\n')

out = []
i = 0
skip_nowtick = False
while i < len(lines):
    ln = lines[i]
    if 'long nowTick' in ln:
        # 跳到配对的 '}'（块结尾）
        j = i
        while j < len(lines) and lines[j].strip() != '}':
            j += 1
        i = j + 1
        continue
    if any(k in ln for k in ('EX_JCT', 'EtaConfig.jct', 'JctDemoOverlay',
                             'applyJctToEngine', 'lastJctApplyAt')):
        i += 1
        continue
    out.append(ln)
    i += 1

io.open(p, 'w', encoding='utf-8', newline='').write('\n'.join(out))
print('EtaBootstrap jct lines removed')
