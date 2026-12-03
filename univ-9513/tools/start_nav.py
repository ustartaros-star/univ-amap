"""Drive the Amap auto 9.5 UI to start a navigation, using color-detected buttons.

Blue action color in this HMI is exactly RGB(26,102,255).
"""
import subprocess
import sys
import time

import cv2
import numpy as np
from PIL import Image

ADB = r'C:\Deepseek\Nav9.5.0013\scrcpy\adb.exe'
WORK = r'C:\Deepseek\Nav9.5.0013\univ-9513\shots'
BLUE = (26, 102, 255)
POI_TAP = (860, 272)  # a POI label in the default map view


def adb(*args):
    try:
        return subprocess.run([ADB] + list(args), capture_output=True, text=True, timeout=25)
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


def blue_buttons(path, min_area=2500):
    im = np.array(Image.open(path).convert('RGB'))
    diff = np.abs(im.astype(np.int16) - np.array(BLUE, dtype=np.int16)).sum(axis=2)
    mask = (diff < 60).astype(np.uint8)
    n, labels, stats, cents = cv2.connectedComponentsWithStats(mask, 8)
    out = []
    for i in range(1, n):
        x, y, w, h, area = stats[i]
        if area >= min_area and w > 40 and h > 20:
            out.append((area, int(cents[i][0]), int(cents[i][1]), x, y, w, h))
    out.sort(reverse=True)
    return out


def main():
    # 1. default map view, tap a POI
    shot('ui_0_map.png')
    tap(*POI_TAP)
    time.sleep(2.0)
    # 2. POI card -> blue navigation button
    p = shot('ui_1_poi.png')
    btns = blue_buttons(p)
    if not btns:
        # maybe the promo card is covering: close it and retry once
        tap(393, 212)
        time.sleep(1.0)
        tap(*POI_TAP)
        time.sleep(2.0)
        p = shot('ui_1b_poi.png')
        btns = blue_buttons(p)
    if not btns:
        print('NO blue button on POI card')
        return 2
    print('poi nav button:', btns[0])
    tap(btns[0][1], btns[0][2])
    time.sleep(3.0)
    # 3. route plan -> start navigation
    p = shot('ui_2_route.png')
    btns = blue_buttons(p)
    if not btns:
        print('NO blue button on route plan')
        return 3
    print('start nav button:', btns[0])
    tap(btns[0][1], btns[0][2])
    time.sleep(7.0)
    shot('ui_3_nav.png')
    print('navigation start attempted')
    return 0


if __name__ == '__main__':
    sys.exit(main())
