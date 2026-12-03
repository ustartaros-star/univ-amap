import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = io.open(p, encoding='utf-8', newline='').read()


def replace_method(text, name, new_body):
    # 匹配 "    private void NAME(...) {" 到匹配的 "    }"
    start = text.find('    private void ' + name + '(')
    if start < 0:
        raise SystemExit('method not found: ' + name)
    i = text.find('\n    }\n', start)
    if i < 0:
        raise SystemExit('method end not found: ' + name)
    end = i + len('\n    }\n')
    return text[:start] + new_body + text[end:]


capture = '''    private void captureCurrent() {
        if (sbX == null) {
            return;
        }
        int x = sbX.getProgress();
        int y = sbY.getProgress();
        float sc = (sbScale.getProgress() + SCALE_MIN) / 100f;
        if (CMP_JCT.equals(selected)) {
            jctX = x;
            jctY = y;
            jctScale = sc;
            return;
        }
        int a = Math.round(sbAlpha.getProgress() * 255f / ALPHA_MAX);
        int fg = 0xFF000000 | (sbFgR.getProgress() << 16)
                | (sbFgG.getProgress() << 8) | sbFgB.getProgress();
        int bg = 0xFF000000 | (sbBgR.getProgress() << 16)
                | (sbBgG.getProgress() << 8) | sbBgB.getProgress();
        if (CMP_NAV.equals(selected)) {
            navX = x;
            navY = y;
            navScale = sc;
            navAlpha = a;
            navFg = fg;
            navBg = bg;
        } else {
            etaX = x;
            etaY = y;
            etaScale = sc;
            etaAlpha = a;
            etaFg = fg;
            etaBg = bg;
        }
    }
'''

refresh = '''    private void refreshSliders() {
        if (sbX == null) {
            return;
        }
        int x;
        int y;
        float sc;
        int a = 255;
        int fg = 0xFFFFFFFF;
        int bg = 0xFF000000;
        if (CMP_JCT.equals(selected)) {
            x = jctX;
            y = jctY;
            sc = jctScale;
        } else if (CMP_NAV.equals(selected)) {
            x = navX;
            y = navY;
            sc = navScale;
            a = navAlpha;
            fg = navFg;
            bg = navBg;
        } else {
            x = etaX;
            y = etaY;
            sc = etaScale;
            a = etaAlpha;
            fg = etaFg;
            bg = etaBg;
        }
        sbX.setProgress(clamp(x, 0, X_MAX));
        sbY.setProgress(clamp(y, 0, Y_MAX));
        sbScale.setProgress(clamp((int) Math.round(sc * 100f) - SCALE_MIN,
                0, SCALE_MAX - SCALE_MIN));
        if (sbAlpha != null) {
            sbAlpha.setProgress(clamp(Math.round(a * ALPHA_MAX / 255f), 0, ALPHA_MAX));
            int fr = (fg >> 16) & 0xFF;
            int fgg = (fg >> 8) & 0xFF;
            int fb = fg & 0xFF;
            int br = (bg >> 16) & 0xFF;
            int bgg = (bg >> 8) & 0xFF;
            int bb = bg & 0xFF;
            sbFgR.setProgress(fr);
            sbFgG.setProgress(fgg);
            sbFgB.setProgress(fb);
            sbBgR.setProgress(br);
            sbBgG.setProgress(bgg);
            sbBgB.setProgress(bb);
        }
        syncLabels();
        updatePreviews();
    }
'''

sync = '''    private void syncLabels() {
        if (tvX == null) {
            return;
        }
        tvX.setText(String.valueOf(sbX.getProgress()));
        tvY.setText(String.valueOf(sbY.getProgress()));
        tvScale.setText(String.valueOf(sbScale.getProgress() + SCALE_MIN));
        if (tvAlpha == null) {
            return;
        }
        tvAlpha.setText(String.valueOf(sbAlpha.getProgress()));
        tvFgR.setText(String.valueOf(sbFgR.getProgress()));
        tvFgG.setText(String.valueOf(sbFgG.getProgress()));
        tvFgB.setText(String.valueOf(sbFgB.getProgress()));
        tvBgR.setText(String.valueOf(sbBgR.getProgress()));
        tvBgG.setText(String.valueOf(sbBgG.getProgress()));
        tvBgB.setText(String.valueOf(sbBgB.getProgress()));
    }
'''

s = replace_method(s, 'captureCurrent', capture)
s = replace_method(s, 'refreshSliders', refresh)
s = replace_method(s, 'syncLabels', sync)
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('tuner jct NPE fixed')
