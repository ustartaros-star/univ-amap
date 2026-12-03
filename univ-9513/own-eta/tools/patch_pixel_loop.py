import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\src\com\dsheta\LaneBarOverlay.java'
s = io.open(p, encoding='utf-8', errors='replace').read()

start = s.index('int dimmed = 0;')
end = s.index('out.setPixels(px, 0, w, 0, 0, w, h);')

new_block = '''int dimmed = 0;
                boolean[] bright = new boolean[px.length];
                for (int k = 0; k < px.length; k++) {
                    bright[k] = ((px[k] >>> 24) & 0xFF) >= 200;
                }
                for (int k = 0; k < px.length; k++) {
                    int p = px[k];
                    int a = (p >>> 24) & 0xFF;
                    if (a <= 8) {
                        continue;
                    }
                    if (a >= 160) {
                        px[k] = 0xFFFFFFFF;
                        continue;
                    }
                    int x = k % w;
                    int y = k / w;
                    boolean nearBright = false;
                    for (int dy = -1; dy <= 1 && !nearBright; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int nx = x + dx;
                            int ny = y + dy;
                            if (nx < 0 || ny < 0 || nx >= w || ny >= h) {
                                continue;
                            }
                            if (bright[ny * w + nx]) {
                                nearBright = true;
                                break;
                            }
                        }
                    }
                    if (nearBright) {
                        /* 白色箭头的抗锯齿边：保留白色，不要变深蓝（否则箭头一圈黑边） */
                        px[k] = (Math.min(255, a * 3) << 24) | 0x00FFFFFF;
                    } else {
                        px[k] = 0xFF1B3E7A;
                        dimmed++;
                    }
                }
                '''
s = s[:start] + new_block + s[end:]
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('patched pixel loop')
