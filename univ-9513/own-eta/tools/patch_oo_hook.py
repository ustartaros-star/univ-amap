import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
base = os.path.join(own, 'work', 'feiping', 'smali')

# GuideBridge 需要的辅助方法由 Java 侧提供：
#   onOoInstance(Object oo)  从 oo 实例反射读 d 字段（GuideInfoProtocolData）并取图标

HOOK = 'invoke-static {p0}, Lcom/dsheta/GuideBridge;->onOoInstance(Ljava/lang/Object;)V'


def hook_method(path, method_sig, tag):
    full = os.path.join(base, path)
    if not os.path.exists(full):
        print('missing', path)
        return False
    s = io.open(full, encoding='utf-8', newline='').read()
    if 'GuideBridge;->onOoInstance' in s:
        print(path, 'already hooked')
        return True
    i = s.find(method_sig)
    if i < 0:
        print(path, 'method not found:', method_sig)
        return False
    j = s.find('.locals', i)
    if j < 0:
        print(path, '.locals not found')
        return False
    nl = s.find('\n', j)
    s = s[:nl + 1] + '    ' + HOOK + '\n' + s[nl + 1:]
    io.open(full, 'w', encoding='utf-8', newline='').write(s)
    print(path, 'hooked', tag)
    return True


hook_method('oo.smali', '.method public c()Landroid/content/Intent;', 'oo.c')
hook_method('oo.smali', '.method public final g()Landroid/content/Intent;', 'oo.g')
print('done')
