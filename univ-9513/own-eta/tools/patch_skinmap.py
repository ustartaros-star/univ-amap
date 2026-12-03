import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'src-jni', 'ds_asvg_hook.c')
s = io.open(p, encoding='utf-8').read()

if 'prepareLoadSkinAttr' not in s:
    add = r'''
/* 观察 CGDNSkinMgr::prepareLoadSkinAttr(CGAttributes*, std::map<int,int>&)
 * 只读遍历 map，记录 skin 属性 id -> 真实资源 id。 */
static void dumpSkinMap(void *mapPtr) {
    if (mapPtr == 0) return;
    ensureMaps2();
    if (!isReadable((uintptr_t) mapPtr, 0x40)) return;
    uintptr_t m = (uintptr_t) mapPtr;
    uintptr_t end = m + 8;
    uintptr_t root = *(uintptr_t *) (end + 0x00);
    char path[768];
    snprintf(path, sizeof(path), "%s/skinmap.log", g_svgDir);
    FILE *f = fopen(path, "ab");
    if (f == 0) return;
    int n = 0;
    uintptr_t cur = root;
    while (cur != 0 && n < 4096) {
        if (!isReadable(cur, 0x30)) break;
        uintptr_t left = *(uintptr_t *) (cur + 0x00);
        if (left != 0) { cur = left; continue; }
        while (cur != 0 && n < 4096) {
            if (!isReadable(cur, 0x30)) break;
            int k = *(int *) (cur + 0x20);
            int v = *(int *) (cur + 0x24);
            char line[64];
            int ln = snprintf(line, sizeof(line), "%d %d\n", k, v);
            fwrite(line, 1, (size_t) ln, f);
            n++;
            uintptr_t right = *(uintptr_t *) (cur + 0x08);
            if (right != 0) { cur = right; break; }
            uintptr_t parent = *(uintptr_t *) (cur + 0x10);
            if (parent == end) { cur = 0; break; }
            cur = parent;
        }
    }
    fclose(f);
    LOGW("skinmap dumped nodes=%d", n);
}

static void skinAttrHook(void *thiz, void *attrs, void *map) {
    dumpSkinMap(map);
    if (g_hooks[4].tramp != 0) {
        ((void (*)(void *, void *, void *)) g_hooks[4].tramp)(thiz, attrs, map);
    }
}
'''
    s = s.replace('static int installImageHooks(void) {', add + '\nstatic int installImageHooks(void) {', 1)
    s = s.replace('''    void *p4 = dlsym(h, "_ZN9GNS_FRAME13CGImageHelper17loadImageFromFileERKNS_13CGCacheStringEbib");
    if (p4) ok += installInlineHook(p4, (void *) hookLoadImageFromFile, 3);''',
                  '''    void *p4 = dlsym(h, "_ZN9GNS_FRAME13CGImageHelper17loadImageFromFileERKNS_13CGCacheStringEbib");
    if (p4) ok += installInlineHook(p4, (void *) hookLoadImageFromFile, 3);
    void *p5 = dlsym(h, "_ZN9GNS_FRAME11CGDNSkinMgr19prepareLoadSkinAttrEPNS_12CGAttributesERNSt6__ndk13mapIiiNS3_4lessIiEENS3_9allocatorINS3_4pairIKiiEEEEEE");
    if (p5) ok += installInlineHook(p5, (void *) skinAttrHook, 4);
    LOGW("skin hook target=%p", p5);''', 1)
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('patched')
else:
    print('already')
