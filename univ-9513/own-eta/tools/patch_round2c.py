import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = io.open(p, encoding='utf-8').read()

if 'EX_ETA_SHOW' not in s:
    s = s.replace('    static final String EX_SRV_SHOW = "srvShow";',
                  '    static final String EX_SRV_SHOW = "srvShow";\n'
                  '    static final String EX_ETA_SHOW = "etaShow";\n'
                  '    static final String EX_NAV_SHOW = "navShow";', 1)

old = '''            EtaConfig.applySrv(context, sx, sy, ssc, sFg, sBg, sA, sShow);
            ServiceAreaOverlay.applyConfig();'''
new = '''            EtaConfig.applySrv(context, sx, sy, ssc, sFg, sBg, sA, sShow);
            boolean eShow = intent.getBooleanExtra(EX_ETA_SHOW, EtaConfig.etaShow);
            boolean nShow = intent.getBooleanExtra(EX_NAV_SHOW, EtaConfig.navShow);
            EtaConfig.setShow(context, eShow, nShow);
            EtaOverlay.applyConfig();
            NavCardOverlay.applyConfig();
            ServiceAreaOverlay.applyConfig();'''
assert old in s
s = s.replace(old, new, 1)

anchor = '            i.putExtra(EX_SRV_SCALE, EtaConfig.srvScale);'
add = (anchor + '\n'
       '            i.putExtra(EX_SRV_FG, EtaConfig.srvFg);\n'
       '            i.putExtra(EX_SRV_BG, EtaConfig.srvBg);\n'
       '            i.putExtra(EX_SRV_ALPHA, EtaConfig.srvAlpha);\n'
       '            i.putExtra(EX_SRV_SHOW, EtaConfig.srvShow);\n'
       '            i.putExtra(EX_ETA_SHOW, EtaConfig.etaShow);\n'
       '            i.putExtra(EX_NAV_SHOW, EtaConfig.navShow);')
if 'i.putExtra(EX_ETA_SHOW' not in s:
    assert anchor in s
    s = s.replace(anchor, add, 1)

old2 = '''        EtaOverlay.update(context, remainDis, etaText, road);
        NavCardOverlay.update(context, distText, nextRoad, icon,
                nextDistText, "", nextNextIcon);'''
new2 = '''        if (EtaConfig.etaShow) {
            EtaOverlay.update(context, remainDis, etaText, road);
        } else {
            EtaOverlay.hide();
        }
        if (EtaConfig.navShow) {
            NavCardOverlay.update(context, distText, nextRoad, icon,
                    nextDistText, "", nextNextIcon);
        } else {
            NavCardOverlay.hide();
        }'''
assert old2 in s
s = s.replace(old2, new2, 1)
io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
print('bootstrap ok')

for fname, ov in (('EtaOverlay', 'etaShow'), ('NavCardOverlay', 'navShow')):
    p = os.path.join(own, 'src', 'com', 'dsheta', fname + '.java')
    s = io.open(p, encoding='utf-8').read()
    if 'EtaConfig.' + ov not in s:
        s = s.replace('    static void applyConfig() {',
                      '    static void applyConfig() {\n'
                      '        if (!EtaConfig.' + ov + ') {\n'
                      '            hide();\n'
                      '            return;\n'
                      '        }', 1)
        io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
        print(fname, 'hide ok')
