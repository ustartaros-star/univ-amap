import cv2
import numpy as np

p = r'C:\Users\raozh\.dsh\attachments\v1\objects\c6\c6f83e89810882c37f8663909969fa15d0e4a015a5ea494abe6ebae03ab53e86'
img = cv2.imread(p)
print('shape', img.shape)
b, g, r = img[:, :, 0].astype(int), img[:, :, 1].astype(int), img[:, :, 2].astype(int)
# blue bar mask
bar = (b > 130) & (b - r > 40) & (b - g > 20)
ys, xs = np.nonzero(bar)
print('bar bbox x', xs.min(), xs.max(), 'y', ys.min(), ys.max(), 'w', xs.max()-xs.min()+1, 'h', ys.max()-ys.min()+1)
x0, x1, y0, y1 = xs.min(), xs.max(), ys.min(), ys.max()
# scan a middle row for white separators (white-ish pixels inside bar)
row = (y0 + y1) // 2
white = (r[row] > 200) & (g[row] > 200) & (b[row] > 200)
runs = []
i = x0
while i <= x1:
    if white[i]:
        j = i
        while j <= x1 and white[j]:
            j += 1
        runs.append((i, j - 1, j - i))
        i = j
    else:
        i += 1
print('white runs at mid row:', runs)
# vertical extent of the separators: take a separator x and measure white column
for (a, bb, w) in runs:
    cx = (a + bb) // 2
    col = (r[:, cx] > 200) & (g[:, cx] > 200) & (b[:, cx] > 200)
    yy = np.nonzero(col)[0]
    if len(yy):
        print('sep x', cx, 'y', yy.min(), yy.max(), 'h', yy.max()-yy.min()+1)
# sample colors: first cell left area vs middle cell
for (x, y, label) in [(x0+20, row, 'cell0-left'), (x0+60, row, 'cell0-right'),
                      ((x0+x1)//2, row, 'middle'), (x1-20, row, 'right')]:
    print(label, 'x', x, 'BGR', img[y, x].tolist())
# average color of the first cell's background vs later cells (excluding white arrows)
for (xa, xb, label) in [(x0+5, x0+30, 'bg-left'), (x0+60, x0+100, 'bg-mid'), (x1-80, x1-10, 'bg-right')]:
    patch = img[y0+10:y1-10, xa:xb]
    pb, pg, pr = patch[:, :, 0].astype(int), patch[:, :, 1].astype(int), patch[:, :, 2].astype(int)
    m = (pb > 100) & (pr < 150)
    if m.sum():
        print(label, 'mean BGR', int(pb[m].mean()), int(pg[m].mean()), int(pr[m].mean()))
