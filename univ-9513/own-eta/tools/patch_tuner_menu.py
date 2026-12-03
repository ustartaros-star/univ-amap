import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = io.open(p, encoding='utf-8').read()
old = 'private static final String[] CMP_NAMES = {"ETA", "\u8868\u5934",'
new = 'private static final String[] CMP_NAMES = {"ETA", "\u5bfc\u822a\u5361",'
if old in s:
    s = s.replace(old, new, 1)
    io.open(p, 'w', encoding='utf-8').write(s)
    print('renamed 表头 -> 导航卡')
elif '\u5bfc\u822a\u5361' in s:
    print('already renamed')
else:
    raise SystemExit('anchor not found')
