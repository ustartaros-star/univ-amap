import io
import os
import sys

from PIL import Image, ImageDraw

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(os.path.dirname(own), 'tools'))
from cmb import CmbPackage  # noqa: E402

libdir = os.path.join(own, 'work', 'feiping', 'lib', 'arm64-v8a')
outdir = os.path.join(own, 'build', 'iconsearch')
os.makedirs(outdir, exist_ok=True)

items = []
for f in sorted(os.listdir(libdir)):
    if not (f.startswith('libcmb') and f.endswith('.so')):
        continue
    try:
        pkg = CmbPackage(os.path.join(libdir, f))
    except Exception as e:
        print('skip', f, e)
        continue
    for e in pkg.entries:
        d = e['data']
        if not d.startswith(b'\x89PNG'):
            continue
        try:
            im = Image.open(io.BytesIO(d)).convert('RGBA')
        except Exception:
            continue
        w, h = im.size
        if 10 <= w <= 80 and 10 <= h <= 80:
            items.append((f, e['index'], w, h, im))

print('small pngs:', len(items))
cell = 44
cols = 30
rows = (len(items) + cols - 1) // cols
sheet = Image.new('RGBA', (cols * cell, rows * (cell + 10)), (18, 24, 20, 255))
dr = ImageDraw.Draw(sheet)
for i, (f, idx, w, h, im) in enumerate(items):
    x = (i % cols) * cell
    y = (i // cols) * (cell + 10)
    thumb = im.copy()
    thumb.thumbnail((cell - 4, cell - 4))
    sheet.alpha_composite(thumb, (x + 2, y + 2))
    dr.text((x + 2, y + cell - 9), '%d' % i, fill=(255, 255, 0, 255))
out = os.path.join(outdir, 'small_icons.png')
sheet.save(out)
print('sheet', out, sheet.size, 'items', len(items))
with open(os.path.join(outdir, 'index.txt'), 'w', encoding='utf-8') as fh:
    for i, (f, idx, w, h, im) in enumerate(items):
        fh.write('%d\t%s\t%d\t%dx%d\n' % (i, f, idx, w, h))
