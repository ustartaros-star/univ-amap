import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'src-jni', 'ds_asvg_hook.c')
s = io.open(p, encoding='utf-8').read()

if 'SKINSTR' not in s:
    anchor = '    fprintf(f, "SKINRAW map=%p\\n", mapPtr);'
    assert anchor in s
    add = anchor + r'''
    for (int q = 0; q < 0x80; q += 8) {
        uintptr_t val = *(uintptr_t *) (((const unsigned char *) mapPtr) + q);
        if (val < 0x1000 || !isReadable(val, 64)) {
            continue;
        }
        char nm[128];
        decodeCgString(val, nm, sizeof(nm));
        fprintf(f, "SKINSTR %02x ptr=%p str16=%s\n", q, (void *) val, nm);
        char u8[96];
        memset(u8, 0, sizeof(u8));
        int k = 0;
        const unsigned char *b = (const unsigned char *) val;
        for (int i = 0; i < 90 && k < 90; i++) {
            unsigned char c = b[i];
            if (c == 0) break;
            if (c >= 32 && c < 127) { u8[k++] = (char) c; }
            else { k = 0; break; }
        }
        if (k > 2) {
            fprintf(f, "SKINSTR8 %02x ptr=%p str8=%s\n", q, (void *) val, u8);
        }
    }
'''
    s = s.replace(anchor, add, 1)
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('string dump added')
else:
    print('already')
