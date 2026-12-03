import os
import struct

p = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'build', 'dsh_sapa_scan.bin')
d = open(p, 'rb').read()
i = 0
recs = []
while i < len(d):
    j = d.find(b'\n', i)
    if j < 0:
        break
    hdr = d[i:j].decode('utf-8', 'replace')
    i = j + 1
    addr = struct.unpack_from('<Q', d, i)[0]
    i += 8
    ln = struct.unpack_from('<i', d, i)[0]
    i += 4
    body = d[i:i + ln]
    i += ln
    recs.append((hdr, addr, body))

name = '余姚服务区'
name8 = name.encode('utf-8')
name16 = name.encode('utf-16le')

for r, (hdr, addr, body) in enumerate(recs):
    off8 = body.find(name8)
    off16 = body.find(name16)
    if off8 < 0 and off16 < 0:
        continue
    print('=== rec', r, hdr, 'base=0x%x' % (addr - 640))
    if off8 >= 0:
        print('  utf8 at body+%d (addr=0x%x)' % (off8, addr - 640 + off8))
    if off16 >= 0:
        print('  utf16 at body+%d (addr=0x%x)' % (off16, addr - 640 + off16))
    # 打印 ±160 字节，按 4 字节 int 解码
    hit = off8 if off8 >= 0 else off16
    a = max(0, hit - 160)
    b = min(len(body), hit + 160)
    seg = body[a:b]
    ints = []
    for k in range(0, len(seg) - 3, 4):
        v = struct.unpack_from('<i', seg, k)[0]
        if 0 < v < 200000 or v in (-1, 0):
            ints.append((a + k, v))
    print('  ints near:', [(off, v) for off, v in ints][:40])
    print('  hex:', seg.hex())
    print()
