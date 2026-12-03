import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
dis = os.path.join(own, 'build', 'autonavi_disasm.txt')
lib = os.path.join(own, 'work', 'feiping', 'lib', 'arm64-v8a', 'libautonavi.so')

lines = open(dis, 'r', encoding='ascii', errors='replace').read().split('\n')
addr_re = re.compile(r'^\s*([0-9a-f]+):\s+([0-9a-f ]+)\s+(\S+)\s*(.*)$')

# 1) 解析字符串内容
d = open(lib, 'rb').read()
for off in (0x28b98e, 0x29770f, 0x234bad):
    end = d.find(b'\x00', off)
    print('str@0x%x = %r' % (off, d[off:end].decode('latin1')))

# 2) 索引
idx_of = {}
for i, ln in enumerate(lines):
    m = addr_re.match(ln)
    if m:
        idx_of[int(m.group(1), 16)] = i

refs = {
    0xb15a1c: 'refA',
    0xb21a3c: 'refB',
    0xb21bd0: 'refC',
}


def block_start(ref):
    idx = idx_of[ref]
    # 向前找上一个函数结束（ret / br / 无条件 b），函数起点 = 其后第一条
    for k in range(idx - 1, max(0, idx - 6000), -1):
        m = addr_re.match(lines[k])
        if not m:
            continue
        mnem = m.group(3)
        ops = m.group(4)
        if mnem in ('ret',) or mnem == 'br' or (mnem == 'b' and '0x' in ops):
            return k + 1
        if mnem == 'bl':
            # 调用后仍属同一函数；继续
            continue
    return None


for ref, name in refs.items():
    i = block_start(ref)
    if i is None:
        print(name, 'not found')
        continue
    m = addr_re.match(lines[i])
    start = int(m.group(1), 16)
    print('=====', name, 'ref', hex(ref), '-> block start 0x%x' % start)
    for j in range(i, min(len(lines), i + 16)):
        print('   ', lines[j])
    print()
