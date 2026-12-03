import io, os
own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'src-jni', 'ds_asvg_hook.c')
s = io.open(p, encoding='utf-8').read()
if 'OBJDUMP' not in s:
    add = '''
static void dumpObj(FILE *f, const char *tag, uintptr_t ptr) {
    unsigned char buf[0x60];
    if (!isReadable(ptr, 0x60)) return;
    memcpy(buf, (const void *) ptr, 0x60);
    fprintf(f, "OBJDUMP %s %p ", tag, (void *) ptr);
    for (int i = 0; i < 0x60; i++) fprintf(f, "%02x", buf[i]);
    fprintf(f, "\\n");
}
'''
    s = s.replace('static void dumpSkinMap(void *mapPtr) {', add + '\nstatic void dumpSkinMap(void *mapPtr) {', 1)
    old = '    fclose(f);\n    LOGW("skinmap raw dumped map=%p", mapPtr);'
    new = ('    for (int q = 0; q < 0x80; q += 8) {\n'
           '        uintptr_t val = *(uintptr_t *) (((const unsigned char *) mapPtr) + q);\n'
           '        if (val >= 0x1000 && isReadable(val, 0x60)) {\n'
           '            dumpObj(f, "M", val);\n'
           '        }\n'
           '    }\n'
           '    fclose(f);\n'
           '    LOGW("skinmap raw dumped map=%p", mapPtr);')
    assert old in s
    s = s.replace(old, new, 1)
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('objdump ok')
else:
    print('already')
