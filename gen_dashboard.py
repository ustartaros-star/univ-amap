"""
从仪表原图生成叠加素材（黑底抠成透明 + 阴影）。

用法：
    1. 把车机仪表原图命名为 dashboard.jpg 放在本文件同目录（1920x720）
    2. 运行： python gen_dashboard.py
    3. 生成 dashboard_fg.png / dashboard_shadow.png，仪表盘叠加.ps1 会自动使用

所有路径都相对本文件所在目录，整个文件夹拷到别的电脑可以直接用。
"""
import os
from PIL import Image, ImageFilter, ImageChops

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "dashboard.jpg")
OUT = HERE

if not os.path.exists(SRC):
    raise SystemExit("找不到 dashboard.jpg，请把仪表原图放到：%s" % SRC)

img = Image.open(SRC).convert("RGB")
W, H = img.size
print("size", W, H)

px = img.load()
# alpha 用 max(R,G,B)：纯红 (255,0,0) 的亮度只有 76，按亮度抠会变半透明，取最大通道才实心
alpha = Image.new("L", (W, H), 0)
ap = alpha.load()
THRESH = 10.0
SCALE = 255.0 - THRESH
for y in range(H):
    for x in range(W):
        r, g, b = px[x, y]
        v = r if r > g else g
        if b > v:
            v = b
        a = (v - THRESH) / SCALE
        if a <= 0:
            ap[x, y] = 0
        elif a >= 1:
            ap[x, y] = 255
        else:
            ap[x, y] = int(255 * (a ** 0.9))

# 前景：保留原色 + 计算出的 alpha
fg = img.copy().convert("RGBA")
fg.putalpha(alpha)
fg_path = os.path.join(OUT, "dashboard_fg.png")
fg.save(fg_path)

# 阴影：紧边（保证白字压浅色地图可读）+ 大范围柔光
tight = alpha.filter(ImageFilter.GaussianBlur(radius=3)).point(lambda v: int(v * 1.0))
wide = alpha.filter(ImageFilter.GaussianBlur(radius=14)).point(lambda v: int(v * 0.55))
sh = ImageChops.lighter(tight, wide)
shadow = Image.new("RGBA", (W, H), (4, 7, 12, 0))
shadow.putalpha(sh)
sh_path = os.path.join(OUT, "dashboard_shadow.png")
shadow.save(sh_path)

nz = sum(1 for v in alpha.getdata() if v > 0)
print("non-transparent pixels: %d (%.1f%%)" % (nz, 100.0 * nz / (W * H)))
print("corner alphas:", ap[0, 0], ap[W - 1, 0], ap[0, H - 1], ap[W - 1, H - 1])
print("fg ->", fg_path, os.path.getsize(fg_path))
print("shadow ->", sh_path, os.path.getsize(sh_path))

# 预览：放到浅色背景上检查可读性
preview = Image.new("RGB", (W, H), (226, 236, 246))
preview.paste(shadow, (0, 0), shadow)
preview.paste(fg, (0, 0), fg)
pv = os.path.join(OUT, "dashboard_preview.png")
preview.save(pv)
print("preview ->", pv)
