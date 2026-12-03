"""Headless navigation starter (fixed-coordinate, verified on this build).

Works from a fresh app start (force-stop -> start) on the car-wash flow:
  dismiss popup -> 洗车 quick button -> blue list nav button -> 开始导航
Retries by pressing BACK if the app is not on the expected screen.
"""
import subprocess, time, sys, os
import numpy as np
from PIL import Image

ADB = r"C:\Deepseek\Nav9.5.0013\scrcpy\adb.exe"
BLUE = np.array([26, 102, 255], dtype=int)


def sh(cmd, timeout=30):
    return subprocess.run([ADB, 'shell', cmd], capture_output=True, timeout=timeout)


def tap(x, y, wait=0.6):
    sh('input tap %d %d' % (x, y))
    time.sleep(wait)


def screencap(path):
    sh('screencap -p -d 0 /sdcard/_nav.png')
    subprocess.run([ADB, 'pull', '/sdcard/_nav.png', path], capture_output=True)
    return np.array(Image.open(path).convert('RGB'))


def find_button(img, min_w=240, min_h=40, min_area=3500, tol=40):
    d = np.abs(img.astype(int) - BLUE).sum(axis=2)
    mask = d < tol * 3
    ys, xs = np.nonzero(mask)
    if len(ys) < min_area:
        return None
    grid = {}
    for y, x in zip(ys, xs):
        grid.setdefault((x // 60, y // 60), []).append((x, y))
    best = None
    for pts in grid.values():
        xs_ = [p[0] for p in pts]; ys_ = [p[1] for p in pts]
        x0, x1, y0, y1 = min(xs_), max(xs_), min(ys_), max(ys_)
        if (x1 - x0) >= min_w and (y1 - y0) >= min_h and len(pts) >= min_area:
            if best is None or len(pts) > best[2]:
                best = ((x0 + x1) // 2, (y0 + y1) // 2, len(pts))
    return best


def main():
    tmp = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)),
                                       '..', 'shots', '_nav_tmp.png'))
    for attempt in range(3):
        tap(1000, 101, 0.5)      # dismiss "new version" popup if present
        tap(139, 134, 4.0)       # 洗车
        tap(470, 407, 3.0)       # blue list nav button
        img = screencap(tmp)
        b = find_button(img, min_w=240, min_h=40, min_area=3000)
        if b:
            tap(b[0], b[1], 8.0)   # 开始导航
        else:
            tap(287, 269, 8.0)     # fallback fixed coordinate
        img = screencap(tmp)
        if not find_button(img, min_w=240, min_h=40, min_area=3000):
            print('navigation started (attempt %d)' % attempt)
            return 0
        print('retry: still on route plan, pressing back')
        sh('input keyevent 4'); time.sleep(1.0)
        sh('input keyevent 4'); time.sleep(1.0)
    print('failed to start navigation')
    return 2


if __name__ == '__main__':
    sys.exit(main())
