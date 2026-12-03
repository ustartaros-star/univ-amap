import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'tuner', 'src', 'com', 'dsheta', 'tuner', 'MainActivity.java')
s = io.open(p, encoding='utf-8').read()

if 'etaShow' not in s:
    s = s.replace('    private boolean srvShow = true;',
                  '    private boolean srvShow = true;\n'
                  '    private boolean etaShow = true;\n'
                  '    private boolean navShow = true;', 1)
    s = s.replace('        srvShow = intent.getBooleanExtra("srvShow", srvShow);',
                  '        srvShow = intent.getBooleanExtra("srvShow", srvShow);\n'
                  '        etaShow = intent.getBooleanExtra("etaShow", etaShow);\n'
                  '        navShow = intent.getBooleanExtra("navShow", navShow);', 1)
    s = s.replace('        i.putExtra("srvShow", srvShow);',
                  '        i.putExtra("srvShow", srvShow);\n'
                  '        i.putExtra("etaShow", etaShow);\n'
                  '        i.putExtra("navShow", navShow);', 1)
    anchor = '        tvStatus = text("", 14, 0xFF7DD3A0, false);'
    assert anchor in s
    insert = '''        android.widget.CheckBox cbShow = new android.widget.CheckBox(this);
        cbShow.setText(CMP_NAV.equals(selected) ? "显示导航卡" : "显示 ETA 卡片");
        cbShow.setTextColor(0xFFE6EAF2);
        cbShow.setChecked(CMP_NAV.equals(selected) ? navShow : etaShow);
        cbShow.setPadding(0, dp(10), 0, 0);
        cbShow.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                if (CMP_NAV.equals(selected)) {
                    navShow = v;
                } else {
                    etaShow = v;
                }
            }
        });
        contentBox.addView(cbShow);

'''
    s = s.replace(anchor, insert + anchor, 1)
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('tuner ok')
else:
    print('already')
