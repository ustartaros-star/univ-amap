import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
dis = os.path.join(own, 'build', 'autonavi_disasm.txt')

lines = open(dis, 'r', encoding='ascii', errors='replace').read().split('\n')
addr_re = re.compile(r'^\s*([0-9a-f]+):\s+([0-9a-f ]+)\s+(\S+)\s*(.*)$')

# 目标：字符串引用所在的指令地址（前面脚本找到的）
refs = {
    'convert(FillSAPAItem?)': 0xb15a1c,
    'convertFacilityType': 0xb21a3c,
    'FillSAPAItem': 0xb21bd0,
}

# 建立地址->行号索引（稀疏：只对 .text 行）
idx_of = {}
text_lines = []
for i, ln in enumerate(lines):
    m = addr_re.match(ln)
    if m:
        a = int(m.group(1), 16)
        idx_of[a] = i
        text_lines.append((a, i))

addrs = sorted(idx_of.keys())
print('text insns:', len(addrs))


def nearest_prologue(ref_addr):
    # 向回最多 3000 条指令，找函数序言：stp x29, x30, [sp, #-N]! 或 sub sp, sp, #N 紧接着 stp
    idx = idx_of[ref_addr]
    for k in range(idx, max(0, idx - 4000), -1):
        m = addr_re.match(lines[k])
        if not m:
            continue
        mnem = m.group(3)
        ops = m.group(4)
        if mnem == 'stp' and 'x29' in ops and 'x30' in ops and '[sp, #-0x' in ops:
            # 检查下一条是否为 mov x29, sp
            nxt = lines[k + 1] if k + 1 < len(lines) else ''
            return int(m.group(1), 16), mnem + ' ' + ops, nxt.strip()
    return None


for name, ref in refs.items():
    r = nearest_prologue(ref)
    print('=====', name, 'ref', hex(ref))
    if not r:
        print('   no prologue found')
        continue
    start, ins, nxt = r
    print('   func_start=0x%x  %s   next: %s' % (start, ins, nxt))
    # 打印起始 12 条
    i = idx_of[start]
    for j in range(i, min(len(lines), i + 14)):
        print('     ', lines[j])
    print()
