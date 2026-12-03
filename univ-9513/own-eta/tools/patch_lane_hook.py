"""把高德的车道回调（onShow*LaneInfo / onHide*LaneInfo / setLaneInfo 等）挂到我们的 LaneBridge。

AndroidWidgetNavi.onShowNaviLaneInfo(I, LaneInfo)  -> LaneBridge.onNaviLaneInfo(Object)
AndroidWidgetNavi.onHideNaviLaneInfo(I)             -> LaneBridge.onHide(int)   scene=0 才真正隐藏
AndroidWidgetCruise.onShowCruiseLaneInfo(LaneInfo)  -> LaneBridge.onCruiseLaneInfo(Object)
AndroidWidgetCruise.onHideCruiseLaneInfo()          -> LaneBridge.onHide()     巡航只记录
se.setLaneInfo(LaneInfo)                            -> LaneBridge.onGenericLaneInfo(Object)
nm.n(LaneInfo, boolean)                             -> LaneBridge.onGenericLaneInfo(Object)
ob.l(LaneInfo)                                      -> LaneBridge.onGenericLaneInfo(Object)
"""
import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
widget = os.path.join(own, 'work', 'feiping', 'smali', 'com', 'autonavi', 'amapauto', 'widget', 'jni')
smali = os.path.join(own, 'work', 'feiping', 'smali')

PATCHES = [
    (os.path.join(widget, 'AndroidWidgetNavi.smali'),
     '.method public static onShowNaviLaneInfo(ILcom/autonavi/amapauto/widget/jni/LaneInfo;)V',
     '    invoke-static {p1}, Lcom/dsheta/LaneBridge;->onNaviLaneInfo(Ljava/lang/Object;)V',
     'LaneBridge;->onNaviLaneInfo', 'navi show'),
    (os.path.join(widget, 'AndroidWidgetNavi.smali'),
     '.method public static onHideNaviLaneInfo(I)V',
     '    invoke-static {p0}, Lcom/dsheta/LaneBridge;->onHide(I)V',
     'LaneBridge;->onHide(I)', 'navi hide'),
    (os.path.join(widget, 'AndroidWidgetCruise.smali'),
     '.method public static onShowCruiseLaneInfo(Lcom/autonavi/amapauto/widget/jni/LaneInfo;)V',
     '    invoke-static {p0}, Lcom/dsheta/LaneBridge;->onCruiseLaneInfo(Ljava/lang/Object;)V',
     'LaneBridge;->onCruiseLaneInfo', 'cruise show'),
    (os.path.join(widget, 'AndroidWidgetCruise.smali'),
     '.method public static onHideCruiseLaneInfo()V',
     '    invoke-static {}, Lcom/dsheta/LaneBridge;->onHide()V',
     'LaneBridge;->onHide()V', 'cruise hide'),
    (os.path.join(smali, 'se.smali'),
     '.method public setLaneInfo(Lcom/autonavi/amapauto/widget/jni/LaneInfo;)V',
     '    invoke-static {p1}, Lcom/dsheta/LaneBridge;->onGenericLaneInfo(Ljava/lang/Object;)V',
     'LaneBridge;->onGenericLaneInfo', 'se.setLaneInfo'),
    (os.path.join(smali, 'nm.smali'),
     '.method public n(Lcom/autonavi/amapauto/widget/jni/LaneInfo;Z)V',
     '    invoke-static {p1}, Lcom/dsheta/LaneBridge;->onGenericLaneInfo(Ljava/lang/Object;)V',
     'LaneBridge;->onGenericLaneInfo', 'nm.n'),
    (os.path.join(smali, 'ob.smali'),
     '.method public static l(Lcom/autonavi/amapauto/widget/jni/LaneInfo;)V',
     '    invoke-static {p0}, Lcom/dsheta/LaneBridge;->onGenericLaneInfo(Ljava/lang/Object;)V',
     'LaneBridge;->onGenericLaneInfo', 'ob.l'),
]

for path, sig, hook, marker, label in PATCHES:
    if not os.path.exists(path):
        print('skip missing', os.path.basename(path))
        continue
    s = io.open(path, encoding='utf-8', newline='').read()
    if marker in s:
        print(label, 'already patched')
        continue
    i = s.find(sig)
    if i < 0:
        print('WARN: signature not found:', label, sig)
        continue
    j = s.find('.locals', i)
    k = s.find('\n', j)
    s = s[:k + 1] + hook + '\n' + s[k + 1:]
    io.open(path, 'w', encoding='utf-8', newline='').write(s)
    print(label, 'patched')
