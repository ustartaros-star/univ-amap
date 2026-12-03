import cv2
import numpy as np

paths = [
    r'C:\Deepseek\Nav9.5.0013\univ-9513\shots\lane_main.png',
    r'C:\Deepseek\Nav9.5.0013\univ-9513\shots\v177_bg2.png',
]
for name in paths:
    img = cv2.imread(name)
    b = img[:, :, 0].astype(int)
    g = img[:, :, 1].astype(int)
    r = img[:, :, 2].astype(int)
    mask = (b > 120) & ((b - r) > 60) & ((b - g) > 20) & (g < 160)
    ys, xs = np.nonzero(mask)
    if len(ys) == 0:
        print(name.split('\\')[-1], 'none')
        continue
    print(name.split('\\')[-1], 'blue px', len(ys),
          'bbox x', xs.min(), xs.max(), 'y', ys.min(), ys.max(),
          'size', xs.max() - xs.min() + 1, 'x', ys.max() - ys.min() + 1)
