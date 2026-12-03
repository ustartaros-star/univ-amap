"""音频焦点诊断插桩（音乐共存问题，v267）

在高德音频焦点请求链路上插入日志，输出到 logcat 与模块回环日志（DshLog）：
  AndroidAudioControl.requestFocusSystem(int hint)      -> hint 值（混音模式最终传给系统的焦点提示）
  o6.D(int durationHint, int audioType)                 -> 实际请求参数
  o6.D 内 AudioConfigData 关键字段                      -> isNeedAudioRequestFocus / isPlayWithoutFocusSucced
  AndroidAudioControl.abandomFocusSystem()              -> 放弃焦点时机

用于判断：音乐共存/压低/暂停 三种设置下 hint 分别是多少、是否一直以 MAY_DUCK 请求焦点。
"""
import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
aac = os.path.join(own, 'work', 'feiping', 'smali', 'com', 'autonavi', 'amapauto', 'jni',
                   'AndroidAudioControl.smali')
o6 = os.path.join(own, 'work', 'feiping', 'smali', 'o6.smali')


def insert_after_locals(path, method_sig, hook, marker):
    s = io.open(path, encoding='utf-8', newline='').read()
    if marker in s:
        print('%s already patched' % os.path.basename(path))
        return
    i = s.find(method_sig)
    if i < 0:
        sys.exit('method not found in %s: %s' % (path, method_sig))
    j = s.find('.locals', i)
    nl = s.find('\n', j)
    if j < 0 or nl < 0:
        sys.exit('.locals not found for %s' % method_sig)
    s = s[:nl + 1] + hook + s[nl + 1:]
    io.open(path, 'w', encoding='utf-8', newline='').write(s)
    print('patched %s :: %s' % (os.path.basename(path), marker))


if not os.path.exists(aac) or not os.path.exists(o6):
    sys.exit('smali not found (need work/feiping tree)')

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

# o6.D(II)I：log 请求参数 + AudioConfigData 关键字段
d_hook = (
    '    invoke-static {p1, p2}, Lcom/dsheta/DshLog;->audioFocusReq(II)V\n'
    '    :audio_cfg_try\n'
    '    iget-object v0, p0, Lo6;->o:Lcom/autonavi/amapauto/jni/config/AudioConfigData;\n'
    '    iget v1, v0, Lcom/autonavi/amapauto/jni/config/AudioConfigData;->audioMode:I\n'
    '    iget v2, v0, Lcom/autonavi/amapauto/jni/config/AudioConfigData;->isNeedAudioRequestFocus:Z\n'
    '    iget v3, v0, Lcom/autonavi/amapauto/jni/config/AudioConfigData;->isPlayWithoutFocusSucced:Z\n'
    '    invoke-static {p1, p2, v1, v2, v3}, Lcom/dsheta/DshLog;->audioFocusCfg(IIIIZ)V\n'
)
insert_after_locals(o6, '.method public D(II)I', d_hook, 'DshLog;->audioFocusReq(II)')
print('audio focus instrumentation done')
