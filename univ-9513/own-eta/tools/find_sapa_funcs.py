import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
dis = os.path.join(own, 'build', 'autonavi_disasm.txt')

targets = {
    'convertFacilityType': 0x29770f,
    'convert': 0x28b98e,
    'FillSAPAItem': 0x234bad,
}

lines = open(dis, 'r', encoding='ascii', errors='replace').read().split('\n')
print('lines', len(lines))

adrp_re = re.compile(r'adrp\s+x(\d+), (0x[0-9a-f]+)')
add_re = re.compile(r'add\s+x(\d+), x(\d+), #(0x[0-9a-f]+)')
addr_re = re.compile(r'^\s*([0-9a-f]+):\s')

hits = []
for idx, ln in enumerate(lines):
    m = adrp_re.search(ln)
    if not m:
        continue
    reg = m.group(1)
    page = int(m.group(2), 16)
    for k in range(idx + 1, min(idx + 8, len(lines))):
        a = add_re.search(lines[k])
        if a and a.group(1) == reg and a.group(2) == reg:
            off = int(a.group(3), 16)
            full = page + off
            for name, tgt in targets.items():
                if full == tgt:
                    hits.append((name, idx, k, tgt))
            break

print('hits', len(hits))
seen = set()
for name, idx, k, tgt in hits:
    key = (name, idx)
    if key in seen:
        continue
    seen.add(key)
    a = addr_re.match(lines[idx])
    print('=====', name, 'ref at insn', lines[idx].strip()[:60], 'ctx addr', a.group(1) if a else '?')
    for j in range(max(0, idx - 12), min(len(lines), k + 16)):
        print('   ', lines[j])
    print()
