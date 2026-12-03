import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
base = os.path.join(own, 'work', 'feiping', 'smali')

# 需要在 GuideBridge 中存在的 ping 方法 -> 打印不同 tag
PINGS = {
    'pingA': 'probe A (v70 oo-create)',
    'pingB': 'probe B (fd sender)',
    'pingC': 'probe C (fo0 sender)',
    'pingD': 'probe D (gl$a sender)',
    'pingE': 'probe E (AndroidProtocolExe sender)',
}


def find_method_start(lines, idx):
    for k in range(idx, -1, -1):
        if lines[k].startswith('.method '):
            return k
    return -1


def insert_hook(path, needle, ping, occurrence=0):
    full = os.path.join(base, path)
    if not os.path.exists(full):
        print('missing file:', path)
        return False
    text = io.open(full, encoding='utf-8', newline='').read()
    if ('Lcom/dsheta/GuideBridge;->%s()V' % ping) in text:
        print('%s already has %s' % (path, ping))
        return True
    lines = text.split('\n')
    seen = 0
    target = -1
    for i, ln in enumerate(lines):
        if needle in ln:
            if seen == occurrence:
                target = i
                break
            seen += 1
    if target < 0:
        print('%s: needle not found: %s' % (path, needle))
        return False
    ms = find_method_start(lines, target)
    if ms < 0:
        print('%s: enclosing method not found' % path)
        return False
    # 找该方法的 .locals
    for j in range(ms, min(len(lines), ms + 20)):
        if lines[j].strip().startswith('.locals'):
            hook = '    invoke-static {}, Lcom/dsheta/GuideBridge;->%s()V' % ping
            lines.insert(j + 1, hook)
            io.open(full, 'w', encoding='utf-8', newline='').write('\n'.join(lines))
            print('%s: hook %s inserted after %s' % (path, ping, lines[j].strip()))
            return True
    print('%s: .locals not found' % path)
    return False


TARGETS = [
    ('v70.smali', 'new-instance v5, Loo;', 'pingA', 0),
    ('fd.smali', 'AUTONAVI_STANDARD_BROADCAST_SEND', 'pingB', 0),
    ('fo0.smali', 'AUTONAVI_STANDARD_BROADCAST_SEND', 'pingC', 0),
    ('gl$a.smali', 'AUTONAVI_STANDARD_BROADCAST_SEND', 'pingD', 0),
    (os.path.join('com', 'autonavi', 'amapauto', 'jni', 'protocol',
                  'AndroidProtocolExe.smali'),
     'AUTONAVI_STANDARD_BROADCAST_SEND', 'pingE', 0),
]

ok = 0
for path, needle, ping, occ in TARGETS:
    if insert_hook(path, needle, ping, occ):
        ok += 1
print('done %d/%d' % (ok, len(TARGETS)))
