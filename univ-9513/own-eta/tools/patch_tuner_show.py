import io
import os
import re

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

    def add_check(method_name, field, label):
        global s
        m = re.search(r'(    private void ' + method_name + r'\(\) \{.*?)(\n        tvStatus = text)', s, re.S)
        assert m, method_name
        body = m.group(1)
        insert = ('        android.widget.CheckBox cb = new android.widget.CheckBox(this);\n'
                  '        cb.setText("' + label + '");\n'
                  '        cb.setTextColor(0xFFE6EAF2);\n'
                  '        cb.setChecked(' + field + ');\n'
                  '        cb.setPadding(0, dp(8), 0, 0);\n'
                  '        cb.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {\n'
                  '            @Override\n'
                  '            public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {\n'
                  '                ' + field + ' = v;\n'
                  '            }\n'
                  '        });\n'
                  '        contentBox.addView(cb);\n')
        s = s[:m.start(2)] + '\n' + insert + s[m.start(2):]
        print(method_name, 'checkbox added')

    add_check('buildEtaContent', 'etaShow', '显示 ETA 卡片')
    add_check('buildNavContent', 'navShow', '显示导航卡')
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('tuner patched')
else:
    print('already')
