import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\src\com\dsheta\LaneBarOverlay.java'
s = io.open(p, encoding='utf-8').read()

old1 = '''            if (front == null || front.length == 0) {
                Log.w(TAG, "lane hide: front empty");
                hideView();
                return;
            }'''
new1 = '''            if (front == null || front.length == 0) {
                Log.w(TAG, "lane hide: front empty navi=" + navi);
                hideOrDefer(navi);
                return;
            }'''
old2 = '''            if (!need) {
                Log.w(TAG, "lane hide: need=false front=" + java.util.Arrays.toString(front)
                        + " navi=" + navi);
                hideView();
                return;
            }'''
new2 = '''            if (!need) {
                Log.w(TAG, "lane hide: need=false front=" + java.util.Arrays.toString(front)
                        + " navi=" + navi);
                hideOrDefer(navi);
                return;
            }'''

helper = '''
    /** 巡航（navi=false）里高德会周期性给空/need=false，不能立刻隐藏；延迟 8s 再看。 */
    private static void hideOrDefer(boolean navi) {
        if (!navi) {
            MAIN.removeCallbacks(HIDE_SOON);
            MAIN.postDelayed(HIDE_SOON, 8000L);
            return;
        }
        hideView();
    }
'''
if 'private static void hideOrDefer' not in s:
    s = s.replace('    private static void hideView() {', helper + '\n    private static void hideView() {', 1)

for a, b in ((old1, new1), (old2, new2)):
    if a not in s:
        print('MISS:', a.splitlines()[0])
    s = s.replace(a, b)
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('patched')
