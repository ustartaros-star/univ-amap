import cv2
import numpy as np

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\shots\main_v198.png'
img = cv2.imread(p)
b, g, r = img[:, :, 0].astype(int), img[:, :, 1].astype(int), img[:, :, 2].astype(int)
blue = (b > 130) & (b - r > 40) & (b - g > 20)
# restrict to top area
blue[130:, :] = False
rows = blue.sum(axis=1)
ys = [y for y in range(img.shape[0]) if rows[y] > 150]
print('bar rows', ys[0], ys[-1], 'h', ys[-1] - ys[0] + 1)
y0, y1 = ys[0], ys[-1]
cols = blue.sum(axis=0)
xs = [x for x in range(img.shape[1]) if cols[x] > 20]
print('bar cols', xs[0], xs[-1], 'w', xs[-1] - xs[0] + 1)
cx0, cx1 = xs[0], xs[-1]
# separators: columns inside bar that are much brighter than neighbourhood and narrow
band = img[y0 + 8:y1 - 8, cx0:cx1]
wh = (band[:, :, 2] > 170) & (band[:, :, 1] > 170) & (band[:, :, 0] > 170)
frac = wh.mean(axis=0)
cands = [(cx0 + i, round(float(frac[i]), 2)) for i in range(len(frac)) if frac[i] > 0.45]
print('white-ish cols', cands[:40])
# background color samples
print('bg left', img[(y0 + y1)//2, cx0 + 8].tolist(), 'bg right', img[(y0 + y1)//2, cx1 - 8].tolist())
