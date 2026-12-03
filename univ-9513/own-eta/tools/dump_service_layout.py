import os
import sys
import struct

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(os.path.dirname(own), 'tools'))
from cmb import CmbPackage, parse_string_pool  # noqa: E402
from layout_rw import Layout  # noqa: E402

libdir = os.path.join(own, 'work', 'feiping', 'lib', 'arm64-v8a')
pkg = CmbPackage(os.path.join(libdir, 'libcmb_Common.so'))

# 名字池
names = None
for e in pkg.entries:
    if e['index'] == 4918 and e['type'] == 1:
        names = parse_string_pool(e['data'])
print('names', len(names) if names else 0)
targets = [n for n in names if 'toilet' in n.lower() or 'service_icons' in n.lower()
           or 'route_repair' in n.lower() or 'first_service' in n.lower()]
print('target names:')
for t in targets:
    print('  ', t, 'idx', names.index(t))

# 布局
for idx in (7964, 8162):
    payload = None
    for e in pkg.entries:
        if e['index'] == idx and e['type'] == 3:
            payload = e['data']
            break
    if payload is None:
        continue
    # 数据可能带包装头；找 0x518 magic
    off = payload.find(struct.pack('<I', 0x518))
    if off < 0:
        print('layout', idx, 'no magic')
        continue
    lay = Layout(payload[off:])
    print('=== layout', idx, 'nodes', lay.count, 'classes sample', lay.classes[:10])
    # 每个 node 首 attr 0x10800022 的 value 猜测为名字池 id
    segs = lay.node_segments()
    found = []
    seg_names = []
    for i, (s, e) in enumerate(segs):
        cls_idx = lay.attr_values[s]
        cls = lay.classes[cls_idx] if cls_idx < len(lay.classes) else '?%d' % cls_idx
        seg_names.append(cls)
        # 在这个节点的所有 attr value 里找 0x4xxx 系列 tokens，low16 与名字索引匹配
        for v in lay.attr_values[s:e]:
            for t in targets:
                ti = names.index(t)
                # 尝试几种编码
                if (v & 0xFFFF) == ti or (v & 0x0FFF) == (ti & 0x0FFF):
                    found.append((i, cls, hex(v), t))
    print('seg classes:', seg_names[:30])
    for f in found[:20]:
        print('  hit node', f)
