import os
import struct
import sys

from PIL import Image, ImageDraw

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(os.path.dirname(own), 'tools'))
from cmb import CmbPackage  # noqa: E402
from asvg_render import parse_asvg, render  # noqa: E402

libdir = os.path.join(own, 'work', 'feiping', 'lib', 'arm64-v8a')
pkg = CmbPackage(os.path.join(libdir, 'libcmb_Common.so'))
asvgs = [e for e in pkg.entries if e['type'] == 7]
print('total asvgs', len(asvgs))

outdir = os.path.join(own, 'build', 'asvg')
os.makedirs(outdir, exist_ok=True)

cell = 72
cols = 16
per_sheet = 160
for s in range(0, len(asvgs), per_sheet):
    chunk = asvgs[s:s + per_sheet]
    rows = (len(chunk) + cols - 1) // cols
    sheet = Image.new('RGBA', (cols * cell, rows * (cell + 12)), (18, 24, 20, 255))
    dr = ImageDraw.Draw(sheet)
    for i, e in enumerate(chunk):
        try:
            img, size = render(parse_asvg(e['data']), 64)
        except Exception:
            continue
        x = (i % cols) * cell
        y = (i // cols) * (cell + 12)
        sheet.paste((255, 255, 255, 255), (x + 4, y + 4), img)
        dr.text((x + 2, y + cell - 2), str(e['index']), fill=(255, 255, 0, 255))
    path = os.path.join(outdir, 'all_%02d.png' % (s // per_sheet))
    sheet.save(path)
    print('saved', path)
