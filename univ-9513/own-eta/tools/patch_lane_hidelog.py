import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\src\com\dsheta\LaneBarOverlay.java'
s = io.open(p, encoding='utf-8').read()

old1 = '''            if (front == null || front.length == 0) {
                hideView();
                return;
            }'''
new1 = '''            if (front == null || front.length == 0) {
                Log.w(TAG, "lane hide: front empty");
                hideView();
                return;
            }'''
old2 = '''            if (!need) {
                hideView();
                return;
            }'''
new2 = '''            if (!need) {
                Log.w(TAG, "lane hide: need=false front=" + java.util.Arrays.toString(front)
                        + " navi=" + navi);
                hideView();
                return;
            }'''
old3 = '''    static void clear() {
        MAIN.removeCallbacks(HIDE_TASK);
        hideView();
    }'''
new3 = '''    static void clear() {
        Log.w(TAG, "lane clear");
        MAIN.removeCallbacks(HIDE_TASK);
        hideView();
    }'''

for a, b in ((old1, new1), (old2, new2), (old3, new3)):
    if a not in s:
        print('MISS:', a.splitlines()[0])
    s = s.replace(a, b)
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('patched')
