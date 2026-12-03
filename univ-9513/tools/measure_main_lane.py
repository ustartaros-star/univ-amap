import cv2
import numpy as np

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\shots\v179_main.png'
img = cv2.imread(p)
# lane bar region: top center, exclude the status card on the right
crop = img[0:150, 900:1350]
b = crop[:, :, 0].astype(int)
g = crop[:, :, 1].astype(int)
r = crop[:, :, 2].astype(int)
# the bar is a saturated blue (#1E63D8-ish): B high, R low
mask = (b > 150) & (r < 120) & (g > 60) & (g < 160)
ys, xs = np.nonzero(mask)
print('blue px', len(ys))
if len(ys):
    print('bbox x', xs.min() + 900, xs.max() + 900, 'w', xs.max() - xs.min() + 1)
    print('bbox y', ys.min(), ys.max(), 'h', ys.max() - ys.min() + 1)
