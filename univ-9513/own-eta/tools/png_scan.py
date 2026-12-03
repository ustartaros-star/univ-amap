import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), '..', 'tools'))
from cmb import CmbPackage  # noqa: E402

from PIL import Image, ImageDraw  # noqa: E402
import io  # noqa: E402

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
libdir = os.path.join(own, 'work', 'feiping', 'lib', 'arm64-v8a')
outdir = os.path.join(own, 'build', 'pngscan')
os.makedirs(outdir, exist_ok=True)

for pkgname in ('libcmb_Common.so', 'libcmb_MainPackage.so',
                'libcmb_TbtPackage.so', 'libcmb_InstrumentPannelLargePackage.so'):
    path = os.path.join(libdir, pkgname)
    if not os.path.exists(path):
        print('missing', pkgname)
        continue
    pkg = CmbPackage(path)
    pngs = []
    for e in pkg.entries:
        if e['type'] != 2:
            continue
        data = e['data']
        if not data.startswith(b'\x89PNG'):
            continue
        try:
            im = Image.open(io.BytesIO(data)).convert('RGBA')
        except Exception:
            continue
        w, h = im.size
        if 16 <= w <= 400 and 16 <= h <= 400:
            pngs.append((e['index'], w, h, im))
    print(pkgname, 'png entries usable:', len(pngs))
    # 缩略图总览：每行 12 个
    cell = 72
    cols = 12
    rows = (len(pngs) + cols - 1) // cols
    sheet = Image.new('RGBA', (cols * cell, rows * (cell + 14)), (30, 30, 30, 255))
    dr = ImageDraw.Draw(sheet)
    for i, (idx, w, h, im) in enumerate(pngs):
        x = (i % cols) * cell
        y = (i // cols) * (cell + 14)
        thumb = im.copy()
        thumb.thumbnail((cell - 6, cell - 6))
        sheet.alpha_composite(thumb, (x + 3, y + 3))
        dr.text((x + 2, y + cell - 10), '%d %dx%d' % (idx, w, h), fill=(255, 255, 0, 255))
    name = pkgname.replace('.so', '') + '_sheet.png'
    sheet.save(os.path.join(outdir, name))
    print('  sheet ->', name)
