import os
import struct
import sys

from PIL import Image, ImageDraw

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(os.path.dirname(own), 'tools'))
from cmb import CmbPackage  # noqa: E402

libdir = os.path.join(own, 'work', 'feiping', 'lib', 'arm64-v8a')
pkg = CmbPackage(os.path.join(libdir, 'libcmb_Common.so'))
asvgs = [e for e in pkg.entries if e['type'] == 7]
print('asvg count', len(asvgs))


def parse_asvg(data):
    magic = data[:8]
    w, h = struct.unpack_from('>ff', data, 8)
    p = 16
    # 跳过 0 或头部字段直到第一个命令（0x01/0x03/0x05/0x07/0x09 等）
    cmds = []
    cur = None
    while p < len(data):
        b = data[p]
        if b in (1, 3, 5, 7, 9, 11, 13):
            # 结束上一条命令
            if cur is not None:
                cmds.append(cur)
            cur = [b, []]
            p += 1
            continue
        if 0x3e <= b <= 0x44 and p + 4 <= len(data):
            v = struct.unpack_from('>f', data, p)[0]
            if -1000 < v < 1000:
                if cur is None:
                    cur = [0, []]
                cur[1].append(round(v, 3))
                p += 4
                continue
        p += 1
    if cur is not None:
        cmds.append(cur)
    return w, h, cmds


def render(icon, size=96):
    w, h, cmds = icon
    img = Image.new('L', (size, size), 0)
    dr = ImageDraw.Draw(img)
    pts = []
    for op, coords in cmds:
        if op == 1:  # moveTo
            if len(pts) >= 3:
                dr.polygon(pts, fill=255)
            pts = []
            for k in range(0, len(coords) - 1, 2):
                pts.append((coords[k], coords[k + 1]))
        elif op == 3:  # lineTo
            for k in range(0, len(coords) - 1, 2):
                pts.append((coords[k], coords[k + 1]))
        elif op == 7:  # cubic curve: 6 control points -> approximate
            for k in range(0, len(coords) - 5, 6):
                x0, y0 = (pts[-1] if pts else (coords[k], coords[k + 1]))
                x1, y1, x2, y2, x3, y3 = coords[k:k + 6]
                for t in range(1, 9):
                    tt = t / 8.0
                    x = (1 - tt) ** 3 * x0 + 3 * (1 - tt) ** 2 * tt * x1 \
                        + 3 * (1 - tt) * tt * tt * x2 + tt ** 3 * x3
                    y = (1 - tt) ** 3 * y0 + 3 * (1 - tt) ** 2 * tt * y1 \
                        + 3 * (1 - tt) * tt * tt * y2 + tt ** 3 * y3
                    pts.append((x, y))
        elif op == 5:  # quadratic: 4 coords
            for k in range(0, len(coords) - 3, 4):
                x0, y0 = (pts[-1] if pts else (coords[k], coords[k + 1]))
                x1, y1, x2, y2 = coords[k:k + 4]
                for t in range(1, 9):
                    tt = t / 8.0
                    x = (1 - tt) ** 2 * x0 + 2 * (1 - tt) * tt * x1 + tt * tt * x2
                    y = (1 - tt) ** 2 * y0 + 2 * (1 - tt) * tt * y1 + tt * tt * y2
                    pts.append((x, y))
        elif op == 9:
            if len(pts) >= 3:
                dr.polygon(pts, fill=255)
            pts = []
    if len(pts) >= 3:
        dr.polygon(pts, fill=255)
    return img, (w, h)


outdir = os.path.join(own, 'build', 'asvg')
os.makedirs(outdir, exist_ok=True)
sheet = Image.new('RGBA', (96 * 10, 96 * 4), (20, 20, 20, 255))
for i, e in enumerate(asvgs[:40]):
    try:
        img, size = render(parse_asvg(e['data']), 96)
    except Exception as ex:
        print('render fail', e['index'], ex)
        continue
    sheet.paste((255, 255, 255, 255), (i % 10 * 96 + 8, i // 10 * 96 + 8), img)
sheet.save(os.path.join(outdir, 'sheet1.png'))
print('sheet saved')
# 打印前 5 个命令解析结果
for e in asvgs[:5]:
    w, h, cmds = parse_asvg(e['data'])
    print('idx', e['index'], 'size', w, h, 'cmds', len(cmds), 'first', cmds[:6])
