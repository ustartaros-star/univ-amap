import os
import sys

import numpy as np
from PIL import Image, ImageDraw

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ws = os.path.dirname(os.path.dirname(own))
sys.path.insert(0, os.path.join(os.path.dirname(own), 'tools'))
from cmb import CmbPackage  # noqa: E402
from asvg_render import parse_asvg, render  # noqa: E402

shot = os.path.join(ws, '主屏服务区卡-设施图标参考.png')
im = Image.open(shot).convert('RGB')
a = np.asarray(im).astype(np.int16)
h, w, _ = a.shape

# 图标行范围
y0, y1 = 412, 460
band = a[y0:y1, :, :]
white = (band[:, :, 0] > 170) & (band[:, :, 1] > 170) & (band[:, :, 2] > 170)
proj = white.sum(axis=0)
cols = np.where(proj > 2)[0]
print('cols with white:', cols.min() if len(cols) else -1, cols.max() if len(cols) else -1)

# 聚类列
groups = []
if len(cols):
    start = cols[0]
    prev = cols[0]
    for c in cols[1:]:
        if c - prev > 4:
            groups.append((start, prev))
            start = c
        prev = c
    groups.append((start, prev))
# 过滤太窄/合并相邻
groups = [(s, e) for s, e in groups if e - s >= 3]
print('x groups:', groups)

# 每个组取上下界
queries = []
for s, e in groups:
    sub = white[:, s:e + 1]
    rows = np.where(sub.sum(axis=1) > 0)[0]
    if len(rows) == 0:
        continue
    t, b = rows.min(), rows.max()
    queries.append((s, y0 + t, e, y0 + b))

print('queries:', queries)
# 保存查询 crop 图以便查看
qdir = os.path.join(own, 'build', 'asvg', 'queries')
os.makedirs(qdir, exist_ok=True)
qmasks = []
for i, (x0, yy0, x1, yy1) in enumerate(queries):
    crop = im.crop((max(0, x0 - 2), max(0, yy0 - 2), min(w, x1 + 3), min(h, yy1 + 3)))
    crop = crop.resize((48, 48), Image.LANCZOS)
    crop.save(os.path.join(qdir, 'q%d.png' % i))
    arr = np.asarray(crop.convert('L'))
    qmask = (arr > 150).astype(np.uint8)
    # 归一化到 48x48 内按 bbox 缩放居中
    ys, xs = np.where(qmask)
    if len(xs) == 0:
        continue
    bb = crop.convert('L').crop((xs.min(), ys.min(), xs.max() + 1, ys.max() + 1))
    bb = bb.resize((40, 40), Image.LANCZOS)
    canvas = Image.new('L', (48, 48), 0)
    canvas.paste(bb, (4, 4))
    qmasks.append(np.asarray(canvas) > 120)
print('query masks', len(qmasks))

# 渲染所有 ASVG 到 48x48 归一化 mask
libdir = os.path.join(own, 'work', 'feiping', 'lib', 'arm64-v8a')
pkg = CmbPackage(os.path.join(libdir, 'libcmb_Common.so'))
asvgs = [e for e in pkg.entries if e['type'] == 7]
print('asvgs', len(asvgs))

cands = []
for e in asvgs:
    try:
        img, size = render(parse_asvg(e['data']), 96)
    except Exception:
        continue
    if img.getbbox() is None:
        continue
    cropped = img.crop(img.getbbox())
    bbox = cropped.getbbox()
    if bbox is None:
        continue
    tight = img.crop(bbox) if (bbox := img.getbbox()) else img
    # bbox 已从 img 裁剪
    arr = np.asarray(cropped.resize((40, 40), Image.LANCZOS))
    canvas = Image.new('L', (48, 48), 0)
    canvas.paste(Image.fromarray(arr), (4, 4))
    m = np.asarray(canvas) > 120
    cands.append((e['index'], m, e['size']))
print('candidates', len(cands))

if qmasks and cands:
    qdir2 = os.path.join(own, 'build', 'asvg', 'matches')
    os.makedirs(qdir2, exist_ok=True)
    sheet = Image.new('RGBA', (48 * 8, 48 * len(qmasks) * 2 + 40), (20, 20, 20, 255))
    for qi, q in enumerate(qmasks):
        scores = []
        for idx, cm, size in cands:
            inter = np.logical_and(q, cm).sum()
            union = np.logical_or(q, cm).sum()
            iou = inter / union if union else 0
            scores.append((iou, idx, cm))
        scores.sort(reverse=True, key=lambda t: t[0])
        print('query', qi, 'top:', [(round(s, 3), i) for s, i, _ in scores[:8]])
        for k in range(8):
            s, idx, cm = scores[k]
            tile = Image.fromarray((cm * 255).astype(np.uint8))
            sheet.paste((255, 255, 255, 255),
                        (k * 48 + 8, qi * 96 + 8), tile)
        qimg = Image.fromarray((q * 255).astype(np.uint8))
        sheet.paste((120, 220, 255, 255), (0 * 48 + 8, qi * 96 + 52), qimg)
    sheet.save(os.path.join(qdir2, 'match_sheet.png'))
    print('sheet saved')
