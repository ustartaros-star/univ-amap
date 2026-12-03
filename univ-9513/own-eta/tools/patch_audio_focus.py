"""音频焦点诊断插桩（v267 起，v269 修复验证器问题）

在高德音频焦点链路上加最小日志（输出 logcat + nvalogs）：
  AndroidAudioControl.requestFocusSystem(int hint) -> hint 值（混音模式最终传给系统的焦点提示）
  AndroidAudioControl.abandomFocusSystem()          -> 放弃焦点时机
  o6.D(int durationHint, int audioType)            -> 实际请求参数

注意（v269）：此处只记录 int 参数，**不要**读 AudioConfigData 的 boolean 字段——
smali 必须用 iget-boolean；用 iget 会让验证器拒绝整个 o6 类（VerifyError，启动崩溃）。
v267/v268 曾用 iget 读 boolean 导致崩溃，本脚本会自动修复该坏块。
"""
import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
aac = os.path.join(own, 'work', 'feiping', 'smali', 'com', 'autonavi', 'amapauto', 'jni',
                   'AndroidAudioControl.smali')
o6 = os.path.join(own, 'work', 'feiping', 'smali', 'o6.smali')

if not os.path.exists(aac) or not os.path.exists(o6):
    sys.exit('smali not found (need work/feiping tree)')


def read(p):
    return io.open(p, encoding='utf-8', newline='').read()


def write(p, s):
    io.open(p, 'w', encoding='utf-8', newline='').write(s)


def insert_after_locals(path, method_sig, hook, marker):
    s = read(path)
    if marker in s:
        print('%s already patched: %s' % (os.path.basename(path), marker))
        return
    i = s.find(method_sig)
    if i < 0:
        sys.exit('method not found in %s: %s' % (path, method_sig))
    j = s.find('.locals', i)
    nl = s.find('\n', j)
    if j < 0 or nl < 0:
        sys.exit('.locals not found for %s' % method_sig)
    write(path, s[:nl + 1] + hook + s[nl + 1:])
    print('patched %s :: %s' % (os.path.basename(path), marker))


# ---- 先修复 v267/v268 的坏块（iget 读 boolean 导致 VerifyError）----
s = read(o6)
if 'audioFocusCfg' in s:
    start = s.find('    invoke-static {p1, p2}, Lcom/dsheta/DshLog;->audioFocusReq(II)V')
    endmark = '    invoke-static {p1, p2, v1, v2, v3}, Lcom/dsheta/DshLog;->audioFocusCfg(IIIIZ)V'
    end = s.find(endmark, start)
    if start >= 0 and end > start:
        end += len(endmark)
        s = s[:start] + '    invoke-static {p1, p2}, Lcom/dsheta/DshLog;->audioFocusReq(II)V' + s[end:]
        write(o6, s)
        print('repaired broken audioFocusCfg block in o6.D')
    else:
        print('warning: audioFocusCfg present but block markers not found')

insert_after_locals(
    aac,
    '.method public static requestFocusSystem(I)I',
    '    invoke-static {p0}, Lcom/dsheta/DshLog;->audioFocus(I)V\n',
    'DshLog;->audioFocus(I)')

insert_after_locals(
    aac,
    '.method public static abandomFocusSystem()V',
    '    invoke-static {}, Lcom/dsheta/DshLog;->audioFocusAbandon()V\n',
    'DshLog;->audioFocusAbandon()')

insert_after_locals(
    o6,
    '.method public D(II)I',
    '    invoke-static {p1, p2}, Lcom/dsheta/DshLog;->audioFocusReq(II)V\n',
    'DshLog;->audioFocusReq(II)')

print('audio focus instrumentation done (v269, minimal & verifier-safe)')
