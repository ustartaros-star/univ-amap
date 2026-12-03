import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'src-jni', 'ds_asvg_hook.c')
s = io.open(p, encoding='utf-8').read()

if 'SKINRAW' not in s:
    # 替换 dumpSkinMap 的主体为：先写原始 0x80 字节，再按三种布局各尝试一次
    start = s.find('static void dumpSkinMap(void *mapPtr) {')
    assert start > 0
    end = s.find('static void skinAttrHook(', start)
    assert end > start
    new = r'''static void writeSkinPairs(FILE *f, uintptr_t mapPtr, int mode) {
    uintptr_t m = mapPtr;
    uintptr_t endNode = 0;
    uintptr_t root = 0;
    int vOff = 0x20;
    if (mode == 0) {
        endNode = m + 0x08;
        root = *(uintptr_t *) (endNode + 0x00);
        vOff = 0x20;
    } else if (mode == 1) {
        endNode = m + 0x10;
        root = *(uintptr_t *) (endNode + 0x00);
        vOff = 0x28;
    } else {
        endNode = m + 0x00;
        root = *(uintptr_t *) (m + 0x00);
        vOff = 0x20;
    }
    int n = 0;
    uintptr_t cur = root;
    fprintf(f, "MODE %d end=%p root=%p\n", mode, (void *) endNode, (void *) root);
    while (cur != 0 && n < 4096) {
        if (!isReadable(cur, 0x40)) break;
        uintptr_t left = *(uintptr_t *) (cur + 0x00);
        if (left != 0) { cur = left; continue; }
        while (cur != 0 && n < 4096) {
            if (!isReadable(cur, 0x40)) break;
            int k = *(int *) (cur + vOff);
            int v = *(int *) (cur + vOff + 4);
            fprintf(f, "%d %d\n", k, v);
            n++;
            uintptr_t right = *(uintptr_t *) (cur + 0x08);
            if (right != 0) { cur = right; break; }
            uintptr_t parent = *(uintptr_t *) (cur + 0x10);
            if (parent == endNode) { cur = 0; break; }
            cur = parent;
        }
    }
    fprintf(f, "MODE %d nodes=%d\n", mode, n);
}

static void dumpSkinMap(void *mapPtr) {
    if (mapPtr == 0) return;
    ensureMaps2();
    if (!isReadable((uintptr_t) mapPtr, 0x80)) return;
    char path[768];
    snprintf(path, sizeof(path), "%s/skinmap.log", g_svgDir);
    FILE *f = fopen(path, "ab");
    if (f == 0) return;
    fprintf(f, "SKINRAW map=%p\n", mapPtr);
    const unsigned char *raw = (const unsigned char *) mapPtr;
    for (int i = 0; i < 0x80; i += 4) {
        unsigned int w = 0;
        memcpy(&w, raw + i, 4);
        fprintf(f, "%02x:%08x\n", i, w);
    }
    for (int mode = 0; mode < 3; mode++) {
        writeSkinPairs(f, (uintptr_t) mapPtr, mode);
    }
    fclose(f);
    LOGW("skinmap raw dumped map=%p", mapPtr);
}

'''
    s = s[:start] + new + s[end:]
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('raw dump added')
else:
    print('already')
