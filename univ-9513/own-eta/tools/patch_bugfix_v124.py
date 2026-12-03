import io
import os
import re

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def rd(p):
    return io.open(p, encoding='utf-8').read()


def wr(p, s, nl='\n'):
    io.open(p, 'w', encoding='utf-8', newline=nl).write(s)


# ---- A. srvShow 隐藏时不能 return（会冻结 ETA/导航卡/限速卡）----
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = rd(p)
old = '''        if (!EtaConfig.srvShow) {
            ServiceAreaOverlay.hide();
            return;
        }
        ServiceAreaOverlay.update(context, sapaName,'''
new = '''        if (!EtaConfig.srvShow) {
            ServiceAreaOverlay.hide();
        } else {
            ServiceAreaOverlay.update(context, sapaName,'''
assert old in s, 'srvShow block'
s = s.replace(old, new, 1)
# 补上 update 调用的收尾括号
s = s.replace('''                facRow0, facRow1, buildRow0, buildRow1);

        boolean nav = isNavigating''',
              '''                    facRow0, facRow1, buildRow0, buildRow1);
        }

        boolean nav = isNavigating''', 1)
# 去掉 dumpExtras 调用（每 5 秒打印完整 extras，属于日志噪音）
s = s.replace('        dumpExtras(intent);\n', '', 1)
wr(p, s)
print('bootstrap fixed')

# ---- B. resetToDefault 补上新字段 ----
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaConfig.java')
s = rd(p)
old = '''        srvX = DEF_SRV_X;
        srvY = DEF_SRV_Y;
        srvScale = DEF_SRV_SCALE;
        save(c);'''
new = '''        srvX = DEF_SRV_X;
        srvY = DEF_SRV_Y;
        srvScale = DEF_SRV_SCALE;
        srvFg = 0xFFFFFFFF;
        srvBg = 0xFF14684A;
        srvAlpha = 255;
        srvShow = true;
        etaShow = true;
        navShow = true;
        limShow = true;
        save(c);'''
assert old in s, 'reset block'
s = s.replace(old, new, 1)
wr(p, s)
print('reset fixed')

# ---- D. 移除 v70 协议分发器注入（风险点：热路径 invoke 我们的类）----
p = os.path.join(own, 'work', 'feiping', 'smali', 'v70.smali')
s = io.open(p, encoding='utf-8', errors='replace').read()
inj = '    invoke-static {p2}, Lcom/dsheta/EtaBootstrap;->onProtocolJson(Ljava/lang/String;)V\n'
if inj in s:
    s = s.replace(inj, '', 1)
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    print('v70 injection removed')
else:
    print('v70 already clean')
