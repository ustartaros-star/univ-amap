import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sm = os.path.join(own, 'work', 'feiping', 'smali')
flt = os.path.join(sm, 'com', 'autonavi', 'amapauto', 'plugin_float')

FWM = os.path.join(flt, 'FloatWindowsManage.smali')
s = io.open(FWM, encoding='utf-8', errors='replace').read()


def java_hash(t):
    h = 0
    for ch in t:
        h = (31 * h + ord(ch)) & 0xFFFFFFFF
    if h >= 0x80000000:
        h -= 0x100000000
    return h


# ---------- 1) hideMap 条件修正 ----------
i = s.find('.method public hideMap()V')
j = s.find('.end method', i)
body = s[i:j]
assert 'if-nez v0, :cond_0' in body
body2 = body.replace('if-nez v0, :cond_0', 'if-eqz v0, :cond_0', 1)
s = s[:i] + body2 + s[j:]
print('hideMap fixed')

# ---------- 2) showmap 去掉 canShowOther 门禁 ----------
i = s.find('.method public control(')
j = s.find('.end method', i)
body = s[i:j]
gate = ('    invoke-static {}, Lcom/autonavi/amapauto/plugin_float/AMapViewManage;->getInstance()'
        'Lcom/autonavi/amapauto/plugin_float/AMapViewManage;\n\n'
        '    move-result-object v5\n\n'
        '    invoke-virtual {v5}, Lcom/autonavi/amapauto/plugin_float/AMapViewManage;->getCanShowOther()Z\n\n'
        '    move-result v5\n\n'
        '    if-eqz v5, :cond_0\n')
if gate in body:
    body = body.replace(gate, '', 1)
    print('showmap gate removed')
else:
    # 宽松匹配
    import re
    pat = re.compile(r'\n\s*invoke-static \{\}, Lcom/autonavi/amapauto/plugin_float/AMapViewManage;->getInstance\(\)[^\n]*\n\s*move-result-object v5\n\s*invoke-virtual \{v5\}, Lcom/autonavi/amapauto/plugin_float/AMapViewManage;->getCanShowOther\(\)Z\n\s*move-result v5\n\s*if-eqz v5, :cond_0\n')
    body, n = pat.subn('\n', body, count=1)
    print('showmap gate removed (regex n=%d)' % n)

# ---------- 3) offset 分支 ----------
off_action = 'com.autonavi.plus.offset'
off_hash = java_hash(off_action)
if off_hash < 0:
    hash_txt = '-0x%x' % (-off_hash)
else:
    hash_txt = '0x%x' % off_hash

# 3a sparse-switch 数据
old_sd = '        -0x2a04e849 -> :sswitch_0\n        0x3eb228ec -> :sswitch_1'
assert old_sd in body, 'sparse data'
body = body.replace(old_sd, old_sd + '\n        %s -> :sswitch_2' % hash_txt, 1)

# 3b packed-switch 数据
old_pd = '    .packed-switch 0x0\n        :pswitch_0\n        :pswitch_1'
assert old_pd in body, 'packed data'
body = body.replace(old_pd, old_pd + '\n        :pswitch_2', 1)

# 3c 新增 :sswitch_2 + :pswitch_2（pswitch_2 复用 showmap 逻辑，但不受 canShowOther 限制）
sswitch2 = '''
    :sswitch_2
    const-string v7, "%s"

    invoke-virtual {v0, v7}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v7

    if-eqz v7, :cond_2

    const/4 v5, 0x2

    goto :goto_1

    .line 147
''' % off_action
body = body.replace('\n    .line 147\n    :pswitch_1', sswitch2 + '    :pswitch_1', 1)

pswitch2 = '''
    :pswitch_2
    const-string v5, "x"

    invoke-virtual {p1, v5, v6}, Landroid/content/Intent;->getIntExtra(Ljava/lang/String;I)I

    move-result v3

    const-string v5, "y"

    invoke-virtual {p1, v5, v6}, Landroid/content/Intent;->getIntExtra(Ljava/lang/String;I)I

    move-result v4

    const-string v5, "w"

    invoke-virtual {p1, v5, v6}, Landroid/content/Intent;->getIntExtra(Ljava/lang/String;I)I

    move-result v2

    const-string v5, "h"

    invoke-virtual {p1, v5, v6}, Landroid/content/Intent;->getIntExtra(Ljava/lang/String;I)I

    move-result v1

    invoke-direct {p0, v3, v4, v2, v1}, Lcom/autonavi/amapauto/plugin_float/FloatWindowsManage;->initOffset(IIII)Landroid/graphics/Rect;

    move-result-object v5

    invoke-virtual {p0, v5}, Lcom/autonavi/amapauto/plugin_float/FloatWindowsManage;->setFloatRect(Landroid/graphics/Rect;)V

    invoke-virtual {p0}, Lcom/autonavi/amapauto/plugin_float/FloatWindowsManage;->showMap()V

    goto :goto_0

    nop
'''
# 插入到 pswitch_1 块之后、nop 之前
anchor = '''    :pswitch_1
    invoke-virtual {p0}, Lcom/autonavi/amapauto/plugin_float/FloatWindowsManage;->hideMap()V

    goto :goto_0
'''
assert anchor in body
body = body.replace(anchor, anchor + pswitch2, 1)

s = s[:i] + body + s[j:]
print('offset branch added')

# ---------- 4) 权限：调用我们的安全申请方法 ----------
i = s.find('.method public showMap()V')
j = s.find('.end method', i)
body = s[i:j]
import re
m = re.search(r'(canDrawOverlays[^\n]*\n(?:[^\n]*\n){0,8}?\s*return-void)', body)
if m and 'tryOverlayPermission' not in body:
    seg = m.group(1)
    newseg = seg.replace('    return-void', '    invoke-static {p0}, Lcom/dsheta/EtaBootstrap;->tryOverlayPermission(Landroid/content/Context;)V\n\n    return-void', 1)
    body = body.replace(seg, newseg, 1)
    print('permission helper injected')
else:
    print('permission branch not matched')
s = s[:i] + body + s[j:]

io.open(FWM, 'w', encoding='utf-8', newline='\n').write(s)
print('FloatWindowsManage patched')

# ---------- 5) 硬编码 id -> 名称回退（LifecycleCallbacks + kc）----------
def patch_ids(path, ctx_reg):
    t = io.open(path, encoding='utf-8', errors='replace').read()
    t2 = t.replace('const v4, 0x7f080128\n\n    invoke-virtual {p1, v4}, Landroid/app/Activity;->findViewById',
                   'invoke-static {p1}, Lcom/dsheta/EtaBootstrap;->idMapSurface(Landroid/content/Context;)I\n\n    move-result v4\n\n    invoke-virtual {p1, v4}, Landroid/app/Activity;->findViewById', 1)
    t2 = t2.replace('const v4, 0x7f0801f2\n\n    invoke-virtual {p1, v4}, Landroid/app/Activity;->findViewById',
                    'invoke-static {p1}, Lcom/dsheta/EtaBootstrap;->idUiSurface(Landroid/content/Context;)I\n\n    move-result v4\n\n    invoke-virtual {p1, v4}, Landroid/app/Activity;->findViewById', 1)
    t2 = t2.replace('const v2, 0x7f080128\n\n    .line 128\n    invoke-virtual {p0, v2}, Landroid/app/Activity;->findViewById',
                    'invoke-static {p0}, Lcom/dsheta/EtaBootstrap;->idMapSurface(Landroid/content/Context;)I\n\n    move-result v2\n\n    .line 128\n    invoke-virtual {p0, v2}, Landroid/app/Activity;->findViewById', 1)
    t2 = t2.replace('const v2, 0x7f0801f2\n\n    .line 228\n    invoke-virtual {p0, v2}, Landroid/app/Activity;->findViewById',
                    'invoke-static {p0}, Lcom/dsheta/EtaBootstrap;->idUiSurface(Landroid/content/Context;)I\n\n    move-result v2\n\n    .line 228\n    invoke-virtual {p0, v2}, Landroid/app/Activity;->findViewById', 1)
    t2 = t2.replace('const v0, 0x7f0801f2\n\n    .line 10\n    invoke-virtual {p0, v0}, Landroid/app/Activity;->findViewById',
                    'invoke-static {p0}, Lcom/dsheta/EtaBootstrap;->idUiSurface(Landroid/content/Context;)I\n\n    move-result v0\n\n    .line 10\n    invoke-virtual {p0, v0}, Landroid/app/Activity;->findViewById', 1)
    if t2 == t:
        print('id patch unchanged:', os.path.basename(path))
    io.open(path, 'w', encoding='utf-8', newline='\n').write(t2)

patch_ids(os.path.join(flt, 'LifecycleCallbacks.smali'), 'p1')
patch_ids(os.path.join(sm, 'kc.smali'), 'p0')
print('id fallback patched')
