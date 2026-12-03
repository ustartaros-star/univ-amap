import json
import os
import re
import struct


def load_records(path):
    d = open(path, 'rb').read()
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
    return recs


def balanced_json(body, start, limit=32768):
    depth = 0
    in_str = False
    esc = False
    for k in range(start, min(len(body), start + limit)):
        c = body[k]
        if in_str:
            if esc:
                esc = False
            elif c == 0x5c:  # backslash
                esc = True
            elif c == 0x22:  # quote
                in_str = False
            continue
        if c == 0x22:
            in_str = True
        elif c == 0x7b:  # {
            depth += 1
        elif c == 0x7d:  # }
            depth -= 1
            if depth == 0:
                return body[start:k + 1]
    return None


def bundle_dir():
    return os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


p = os.path.join(bundle_dir(), 'build', 'sapa_poiinfos.bin')
recs = load_records(p)
print('records:', len(recs))
seen = 0
for r, (hdr, addr, body) in enumerate(recs):
    for marker in (b'{"code":"1","data":{"poiInfos"', b'"poiInfos"'):
        pos = body.find(marker)
        if pos < 0:
            continue
        # 若 marker 不是完整起点，向前找 "{"
        start = pos
        if marker.startswith(b'"poiInfos'):
            start = body.rfind(b'{', 0, pos)
            if start < 0:
                continue
        js = balanced_json(body, start)
        if js is None:
            print('rec', r, 'json not closed at', pos)
            continue
        txt = js.decode('utf-8', 'replace')
        try:
            doc = json.loads(txt)
        except Exception as e:
            print('rec', r, 'json parse failed:', e, 'len', len(txt))
            print(txt[:300])
            continue
        seen += 1
        print('=== rec', r, hdr, 'json len', len(txt))
        data = doc.get('data', {})
        infos = data.get('poiInfos') or []
        print('poiInfos:', len(infos))
        for poi in infos:
            bi = poi.get('basicInfo') or {}
            print(' -', bi.get('name'), 'industry=', bi.get('industry'),
                  'typeCode=', bi.get('typeCode'), 'poiId=', bi.get('poiId'))
            for ch in poi.get('childInfos') or []:
                print('     child:', ch.get('industry'), '|', ch.get('name'))
            # 其它字段
            extra = {k: v for k, v in poi.items() if k not in ('basicInfo', 'childInfos')}
            if extra:
                print('     extra:', extra)
        if seen >= 2:
            raise SystemExit
