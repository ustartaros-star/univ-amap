import os
import struct
from collections import Counter

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'build', 'conv.bin')
d = open(p, 'rb').read()
print('dump size', len(d))

MAGIC = 0x44534356
pos = 0
records = []
while pos + 24 <= len(d):
    magic, count, nlo, nhi, clo, chi = struct.unpack_from('<6i', d, pos)
    if magic != MAGIC:
        print('bad magic at', pos, hex(magic))
        break
    pos += 24
    navi = d[pos:pos + 2048]
    pos += 2048
    csapa = d[pos:pos + 2048]
    pos += 2048
    followCount = struct.unpack_from('<i', d, pos)[0]
    pos += 4
    follows = []
    ok = True
    for _ in range(followCount):
        b, k, lo, hi = struct.unpack_from('<4i', d, pos)
        pos += 16
        blob = d[pos:pos + 192]
        pos += 192
        follows.append((b, k, (hi << 32) | (lo & 0xffffffff), blob))
        if len(blob) < 192:
            ok = False
    if not ok:
        break
    records.append({'count': count, 'navi': navi, 'csapa': csapa, 'follows': follows})

print('records', len(records))

name_yy = '余姚服务区'.encode('utf-8')
name_sx = '绍兴服务区'.encode('utf-8')


def find_strings(blob, names):
    out = []
    for nm in names:
        start = 0
        while True:
            i = blob.find(nm, start)
            if i < 0:
                break
            out.append(i)
            start = i + 1
    return out


for idx, rec in enumerate(records[-6:]):
    navi_hits = find_strings(rec['navi'], [name_yy, name_sx])
    csapa_hits = find_strings(rec['csapa'], [name_yy, name_sx])
    f_hits = []
    for b, k, ptr, blob in rec['follows']:
        hits = find_strings(blob, [name_yy, name_sx])
        if hits:
            f_hits.append((b, hex(k), hex(ptr), hits, blob[:80]))
    print('=== rec', idx, 'count', rec['count'],
          'navi hits', navi_hits, 'csapa hits', csapa_hits,
          'follows', len(rec['follows']), 'follow name hits', len(f_hits))
    for h in f_hits[:5]:
        print('   follow', h[0], h[1], h[2], 'offs', h[3])

# 在所有 follow blob 里找设施关键字（充电/停车/加油/餐饮/卫生间/维修/超市）
keywords = ['充电', '停车', '加油', '餐饮', '卫生', '维修', '超市', '购物', '便利店', '医疗', '淋浴']
for idx, rec in enumerate(records[-4:]):
    print('=== rec', idx, 'keywords in follows')
    for b, k, ptr, blob in rec['follows']:
        for kw in keywords:
            kb = kw.encode('utf-8')
            if kb in blob:
                i = blob.find(kb)
                ctx = blob[max(0, i - 40):i + 60]
                print('   kw', kw, 'follow', b, hex(k), 'ctx', ctx.hex())
                break
