import os
import struct

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def load(path, name):
    d = open(path, 'rb').read()
    if len(d) % 4:
        d = d + b'\0' * (4 - len(d) % 4)
    hits = []
    p = 0
    nameb = name.encode('utf-8')
    while p + 12 <= len(d):
        off, rl, _ = struct.unpack_from('<iii', d, p)
        p += 12
        body = d[p:p + rl]
        p += rl
        i = body.find(nameb)
        if i < 0:
            continue
        hits.append((i, body))
    return hits


yy = load(os.path.join(own, 'build', 'safe_scan1.bin'), '余姚服务区')
yn = load(os.path.join(own, 'build', 'safe_scan2.bin'), '益农服务区')
print('hits yy', len(yy), 'yn', len(yn))

# 打印每个 hit 中 name 前后 64 字节的十六进制与整数，找结构化记录
def show(hits, tag):
    print('====', tag)
    for k, (i, body) in enumerate(hits):
        lo = max(0, i - 48)
        hi = min(len(body), i + 160)
        seg = body[lo:hi]
        # 只看有指针/浮点特征的
        print('hit%d nameOff=%d len=%d' % (k, i, len(body)))
        print('  hex:', seg.hex())
        ints = []
        for off in range(0, len(seg) - 3, 4):
            v = struct.unpack_from('<i', seg, off)[0]
            if -100000 < v < 100000:
                ints.append((lo + off - i, v))
        print('  relInts:', ints[:40])


show(yy[:6], '余姚')
show(yn[:6], '益农')
