import io
import os
import struct

from PIL import Image, ImageDraw

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
libdir = os.path.join(own, 'work', 'feiping', 'lib', 'arm64-v8a')
outdir = os.path.join(own, 'build', 'soiconsearch')
os.makedirs(outdir, exist_ok=True)

items = []
for f in sorted(os.listdir(libdir)):
    if not f.endswith('.so'):
        continue
    d = open(os.path.join(libdir, f), 'rb').read()
    pos = 0
    while True:
        i = d.find(b'\x89PNG\r\n\x1a\n', pos)
        if i < 0:
            break
        pos = i + 8
        # 解析 IHDR 宽高
        if d[i + 12:i + 16] != b'IHDR':
            continue
        w, h = struct.unpack('>II', d[i + 16:i + 24])
        if not (4 <= w <= 160 and 4 <= h <= 160):
            continue
        j = d.find(b'IEND', i)
        if j < 0:
            continue
        end = j + 8  # IEND + crc
        blob = d[i:end]
        try:
            im = Image.open(io.BytesIO(blob)).convert('RGBA')
        except Exception:
            continue
        items.append((f, i, w, h, im))

print('embedded pngs:', len(items))
cell = 48
cols = 30
rows = max(1, (len(items) + cols - 1) // cols)
sheet = Image.new('RGBA', (cols * cell, rows * (cell + 10)), (16, 20, 18, 255))
dr = ImageDraw.Draw(sheet)
for k, (f, off, w, h, im) in enumerate(items):
    x = (k % cols) * cell
    y = (k // cols) * (cell + 10)
    thumb = im.copy()
    thumb.thumbnail((cell - 4, cell - 4))
    sheet.alpha_composite(thumb, (x + 2, y + 2))
    dr.text((x + 2, y + cell - 9), '%d' % k, fill=(255, 255, 0, 255))
out = os.path.join(outdir, 'so_icons.png')
sheet.save(out)
print('sheet', out, sheet.size)
with open(os.path.join(outdir, 'index.txt'), 'w', encoding='utf-8') as fh:
    for k, (f, off, w, h, im) in enumerate(items):
        fh.write('%d\t%s\t0x%x\t%dx%d\n' % (k, f, off, w, h))
