import os
import sys

import numpy as np
from PIL import Image

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ws = os.path.dirname(os.path.dirname(own))  # workspace root

shot = os.path.join(ws, '主屏服务区卡-设施图标参考.png')
im = Image.open(shot).convert('RGB')
W, H = im.size
print('shot size', im.size)
a = np.asarray(im).astype(np.int16)

# 绿色卡底: 近似 (0..80, 80..130, 60..110)，找最大绿块
green = (a[:, :, 1] > 70) & (a[:, :, 1] < 150) & (a[:, :, 0] < 90) & (a[:, :, 2] < 120)
ys, xs = np.where(green)
if len(xs):
    print('green bbox', xs.min(), ys.min(), xs.max(), ys.max())

# 白色图标: 高亮度
white = (a[:, :, 0] > 200) & (a[:, :, 1] > 200) & (a[:, :, 2] > 200)
# 限制在卡片范围内（根据截图观察：红框区域）
sub = np.zeros_like(white)
x0, x1 = 10, 660
y0, y1 = 380, 500
sub[y0:y1, x0:x1] = white[y0:y1, x0:x1]
print('white pixels in card icon area', sub.sum())

# 连通域（简单 BFS）
from collections import deque
visited = np.zeros_like(sub, dtype=bool)
boxes = []
h, w = sub.shape
for yy in range(y0, y1):
    for xx in range(x0, x1):
        if sub[yy, xx] and not visited[yy, xx]:
            q = deque([(yy, xx)])
            visited[yy, xx] = True
            minx = maxx = xx
            miny = maxy = yy
            cnt = 0
            while q:
                cy, cx = q.popleft()
                cnt += 1
                minx = min(minx, cx)
                maxx = max(maxx, cx)
                miny = min(miny, cy)
                maxy = max(maxy, cy)
                for dy in (-1, 0, 1):
                    for dx in (-1, 0, 1):
                        ny, nx = cy + dy, cx + dx
                        if y0 <= ny < y1 and x0 <= nx < x1 and sub[ny, nx] and not visited[ny, nx]:
                            visited[ny, nx] = True
                            q.append((ny, nx))
            if cnt >= 20:
                boxes.append((minx, miny, maxx, maxy, cnt))
boxes.sort(key=lambda b: b[0])
print('components:', len(boxes))
for b in boxes:
    print('  box', b, 'size', b[2] - b[0] + 1, b[3] - b[1] + 1)
