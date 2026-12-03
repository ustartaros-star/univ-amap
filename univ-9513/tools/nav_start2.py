"""Robust navigation starter: works from home OR route-plan screen.

Steps:
 1. take screenshot of display 0
 2. if a wide blue "开始导航" button is already visible -> tap it
 3. else tap 洗车 quick button -> wait -> tap blue list nav button -> wait -> tap wide blue start button
Verifies by screenshot after start.
"""
import subprocess, time, sys, os
import numpy as np
from PIL import Image

ADB = r"C:\Deepseek\Nav9.5.0013\scrcpy\adb.exe"
BLUE = (26, 102, 255)


def sh(cmd, timeout=30):
    return subprocess.run([ADB, 'shell', cmd], capture_output=True, timeout=timeout)


def tap(x, y):
    sh('input tap %d %d' % (x, y))


def screencap(path):
    sh('screencap -p -d 0 /sdcard/_nav.png')
    subprocess.run([ADB, 'pull', '/sdcard/_nav.png', path], capture_output=True)
    return np.array(Image.open(path).convert('RGB'))


def find_blue(img, area_min=1500, w_min=150):
    """find connected blue regions; return (cx,cy,w,h,area) best by area"""
    h, w, _ = img.shape
    mask = (np.abs(img[:, :, 0].astype(int) - BLUE[0]) < 25) & \
           (np.abs(img[:, :, 1].astype(int) - BLUE[1]) < 25) & \
           (np.abs(img[:, :, 2].astype(int) - BLUE[2]) < 25)
    # simple downscale scan
    ys, xs = np.nonzero(mask)
    if len(ys) == 0:
        return None
    # cluster by coarse grid
    best = None
    grid = {}
    for y, x in zip(ys, xs):
        key = (x // 40, y // 40)
        grid.setdefault(key, []).append((x, y))
    for key, pts in grid.items():
        if len(pts) < 20:
            continue
        xs_ = [p[0] for p in pts]; ys_ = [p[1] for p in pts]
        x0, x1, y0, y1 = min(xs_), max(xs_), min(ys_), max(ys_)
        area = len(pts)
        if area >= area_min and (x1 - x0) >= w_min and (y1 - y0) >= 15:
            cand = ((x0 + x1) // 2, (y0 + y1) // 2, x1 - x0, y1 - y0, area)
            if best is None or cand[4] > best[4]:
                best = cand
    return best


def main():
    tmp = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'shots', '_nav_tmp.png')
    tmp = os.path.abspath(tmp)
    for attempt in range(3):
        img = screencap(tmp)
        b = find_blue(img)
        if b and b[2] >= 250 and b[3] >= 45:      # wide button = 开始导航
            tap(b[0], b[1])
            print('tapped wide blue start button', b)
            time.sleep(7)
            break
        if attempt == 0:
            tap(1000, 101)          # dismiss popup X if any
            time.sleep(0.6)
            tap(139, 134)           # 洗车 quick button
            time.sleep(3.5)
        elif attempt == 1:
            b2 = find_blue(img, area_min=1500, w_min=60)
            if b2:
                tap(b2[0], b2[1])
                print('tapped list nav button', b2)
                time.sleep(3)
        else:
            print('failed to reach route plan')
            return 2
    # verify
    img = screencap(tmp)
    b = find_blue(img, area_min=4000, w_min=250)
    if b:
        print('still on route plan, tapping', b)
        tap(b[0], b[1])
        time.sleep(7)
    print('start navigation done')
    return 0


if __name__ == '__main__':
    sys.exit(main())
