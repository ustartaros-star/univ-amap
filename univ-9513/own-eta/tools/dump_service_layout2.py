import os
import sys
import struct

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(os.path.dirname(own), 'tools'))
from cmb import CmbPackage, parse_string_pool  # noqa: E402
from layout_rw import Layout  # noqa: E402

libdir = os.path.join(own, 'work', 'feiping', 'lib', 'arm64-v8a')
pkg = CmbPackage(os.path.join(libdir, 'libcmb_Common.so'))

names = None
for e in pkg.entries:
    if e['index'] == 4918 and e['type'] == 1:
        names = parse_string_pool(e['data'])
        break
print('names', len(names))

watch = {}
for i, n in enumerate(names):
    low = n.lower()
    if any(k in low for k in ('fl_div_', 'siv_bg_', 'siv_', 'cl_first_service',
                              'cl_second_service', 'cl_route_toilet', 'cl_route_repair',
                              'cl_route_gas_station', 'csb_first_service', 'stv_text_toilet')):
        if i < 4200:
            watch[i] = n
print('watch entries', len(watch))


def try_layouts(payload):
    out = []
    off = 0
    while off + 8 <= len(payload):
        if struct.unpack_from('<I', payload, off)[0] != 0x518:
            off += 4
            continue
        size = struct.unpack_from('<I', payload, off + 4)[0]
        if size <= 0 or off + size > len(payload):
            off += 4
            continue
        try:
            lay = Layout(payload[off:off + size])
            out.append((off, size, lay))
        except Exception:
            pass
        off += (size + 3) & ~3
    return out


for idx in (7964, 8162):
    payload = None
    for e in pkg.entries:
        if e['index'] == idx and e['type'] == 3:
            payload = e['data']
            break
    if payload is None:
        continue
    lays = try_layouts(payload)
    print('=== entry', idx, 'layouts found', len(lays))
    for off, size, lay in lays:
        print('  layout@%x size=%d nodes=%d classes=%s' % (off, size, lay.count, lay.classes[:8]))
        segs = lay.node_segments()
        hits = {}
        for si, (s, e) in enumerate(segs):
            cls_idx = lay.attr_values[s]
            cls = lay.classes[cls_idx] if cls_idx < len(lay.classes) else '?'
            for ai in range(s, e):
                aid = lay.attr_ids[ai]
                val = lay.attr_values[ai]
                for wid, wname in watch.items():
                    if (val & 0xFFFF) == wid or (val & 0x3FFF) == (wid & 0x3FFF):
                        hits.setdefault((si, cls), []).append((hex(aid), hex(val), wname))
        for k, v in list(hits.items())[:30]:
            print('   node', k[0], k[1], v[:6])
