import os
import sys

import numpy as np
from PIL import Image

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ws = os.path.dirname(os.path.dirname(own))
sys.path.insert(0, os.path.join(os.path.dirname(own), 'tools'))
from cmb import CmbPackage  # noqa: E402
from asvg_render import parse_asvg, render  # noqa: E402

shot = os.path.join(ws, '主屏服务区卡-设施图标参考.png')
im = Image.open(shot).convert('RGB')


def norm_mask_from_array(arr, size=40):
    m = arr > 120
    ys, xs = np.where(m)
    if len(xs) == 0:
        return None
    sub = Image.fromarray((m * 255).astype(np.uint8)).crop(
        (xs.min(), ys.min(), xs.max() + 1, ys.max() + 1))
    sub = sub.resize((size, size), Image.LANCZOS)
    canvas = Image.new('L', (48, 48), 0)
    canvas.paste(sub, ((48 - size) // 2, (48 - size) // 2))
    return np.asarray(canvas) > 120


# 5 个图标槽（根据投影合并）
slots = [(55, 89), (100, 130), (146, 170), (187, 216), (231, 258)]
y0, y1 = 419, 454
queries = []
for (x0, x1) in slots:
    crop = im.crop((x0 - 2, y0 - 2, x1 + 3, y1 + 3)).resize((48, 48), Image.LANCZOS)
    arr = np.asarray(crop.convert('L'))
    q = norm_mask_from_array(arr, 40)
    if q is not None:
        queries.append(((x0, x1), q))
print('queries', len(queries))

libdir = os.path.join(own, 'work', 'feiping', 'lib', 'arm64-v8a')
pkg = CmbPackage(os.path.join(libdir, 'libcmb_Common.so'))
asvgs = [e for e in pkg.entries if e['type'] == 7]

cands = []
for e in asvgs:
    try:
        img, size = render(parse_asvg(e['data']), 96)
    except Exception:
        continue
    bbox = img.getbbox()
    if bbox is None:
        continue
    n = norm_mask_from_array(np.asarray(img), 40)
    if n is None:
        continue
    area = n.sum()
    if area < 150 or area > 1500:
        continue
    cands.append((e['index'], n))
print('candidates', len(cands))

qdir = os.path.join(own, 'build', 'asvg', 'matches')
os.makedirs(qdir, exist_ok=True)
sheet = Image.new('RGBA', (48 * 12, 48 * len(queries) * 2 + 60), (18, 24, 20, 255))
for qi, (slot, q) in enumerate(queries):
    scores = []
    for idx, cm in cands:
        inter = np.logical_and(q, cm).sum()
        union = np.logical_or(q, cm).sum()
        iou = inter / union if union else 0
        scores.append((iou, idx, cm))
    scores.sort(reverse=True, key=lambda t: t[0])
    print('slot', slot, 'top:', [(round(s, 3), i) for s, i, _ in scores[:10]])
    # query 显示
    qimg = Image.fromarray((q * 255).astype(np.uint8)).convert('RGBA')
    sheet.paste((120, 220, 255, 255), (4, qi * 96 + 4), qimg)
    # top10
    for k in range(10):
        s, idx, cm = scores[k]
        tile = Image.fromarray((cm * 255).astype(np.uint8)).convert('RGBA')
        sheet.paste((255, 255, 255, 255), (52 + k * 48, qi * 96 + 4), tile)
        # 标注索引用小像素（简单省略）
sheet.save(os.path.join(qdir, 'match_sheet2.png'))
print('sheet saved')
