"""Robust Amap auto 9.5 nav starter for the LDPlayer setup.

Flow: (preview window out of the way) -> tap car-wash quick button -> tap the
blue navigate button of the first result -> tap the blue start-navigation
button.  Blue action colour is RGB(26,102,255).
"""
import re
import subprocess
import sys
import time

import cv2
import numpy as np
from PIL import Image

ADB = r'C:\Deepseek\Nav9.5.0013\scrcpy\adb.exe'
WORK = r'C:\Deepseek\Nav9.5.0013\univ-9513\shots'
BLUE = (26, 102, 255)
PKG = 'com.autonavi.amapauto'
QUICK_BTN = (139, 134)   # car wash quick button in the idle home panel


def adb(*args, timeout=25):
    try:
        return subprocess.run([ADB] + list(args), capture_output=True, text=True, encoding='utf-8', errors='replace', timeout=timeout)
    except subprocess.TimeoutExpired:
        print('ADB TIMEOUT:', args)
        return None


def shot(name):
    path = WORK + '\\' + name
    adb('shell', 'screencap -p -d 0 /sdcard/_ui.png')
    adb('pull', '/sdcard/_ui.png', path)
    return path


def tap(x, y):
    adb('shell', 'input tap %d %d' % (x, y))


def swipe(x1, y1, x2, y2, ms=900):
    adb('shell', 'input swipe %d %d %d %d %d' % (x1, y1, x2, y2, ms))


def blue_buttons(path, min_area=1200, xmax=700):
    im = np.array(Image.open(path).convert('RGB'))
    diff = np.abs(im.astype(np.int16) - np.array(BLUE, dtype=np.int16)).sum(axis=2)
    mask = (diff < 70).astype(np.uint8)
    n, labels, stats, cents = cv2.connectedComponentsWithStats(mask, 8)
    out = []
    for i in range(1, n):
        x, y, w, h, area = stats[i]
        if area >= min_area and w > 30 and h > 18 and x + w / 2 < xmax:
            out.append(dict(area=int(area), cx=int(cents[i][0]), cy=int(cents[i][1]),
                            x=int(x), y=int(y), w=int(w), h=int(h)))
    out.sort(key=lambda d: (d['y'], -d['area']))
    return out


def list_nav_buttons(path):
    """the 56x56 blue 'navigate' square inside the nearby-list panel"""
    res = []
    for b in blue_buttons(path, min_area=1500, xmax=640):
        if b['y'] > 240 and 34 <= b['w'] <= 100 and 34 <= b['h'] <= 100:
            res.append(b)
    return res


def preview_pos():
    r = adb('shell', 'dumpsys window windows')
    if r is None or not r.stdout:
        return None
    m = re.search(r'叠加视图[^}]*?mAttrs=\{\((\d+),(\d+)\)\((\d+)x(\d+)\)', r.stdout)
    if m:
        return tuple(int(v) for v in m.groups())
    return None


def main():
    pos = preview_pos()
    print('preview window:', pos)
    if pos and pos[0] < 300 and pos[1] < 300:
        print('moving preview window out of the way')
        swipe(500, 200, 1500, 620, 900)
        time.sleep(1.0)

    # idle home panel -> quick button
    shot('nav_0_idle.png')
    tap(*QUICK_BTN)
    time.sleep(3.6)
    p = shot('nav_1_list.png')
    btns = list_nav_buttons(p)
    if not btns:
        time.sleep(2.0)
        p = shot('nav_1b_list.png')
        btns = list_nav_buttons(p)
    if not btns:
        print('NO blue nav button in list')
        return 2
    b = btns[0]
    print('list nav button:', b)
    tap(b['cx'], b['cy'])
    time.sleep(3.2)
    p = shot('nav_2_route.png')
    btns = blue_buttons(p, min_area=4000)
    if not btns:
        time.sleep(1.5)
        p = shot('nav_2b_route.png')
        btns = blue_buttons(p, min_area=4000)
    if not btns:
        print('NO blue start button on route plan')
        return 3
    b = btns[0]
    print('start button:', b)
    tap(b['cx'], b['cy'])
    time.sleep(7.5)
    p = shot('nav_3_guidance.png')
    print('navigation started (screenshot %s)' % p)
    return 0


if __name__ == '__main__':
    sys.exit(main())




