"""车机导航音源桥插桩（方案A，v271）

在 9.5 的 TTS 生命周期方法里回调模块的 VehAudioBridge：
  AndroidAudioControl.playByTextToSpeech(...)  -> VehAudioBridge.onTtsStart()
  AndroidAudioControl.playByAudioTrack(...)    -> VehAudioBridge.onTtsStart()
  AndroidAudioControl.stopTextToSpeech()       -> VehAudioBridge.onTtsEnd()
  AndroidAudioControl.stopAudioTrack(...)      -> VehAudioBridge.onTtsEnd()

VehAudioBridge 用移植进来的 com.incall SDK 向车机注册导航音源（SourceType.NAVI），
以便"音乐共存 + 方向盘调导航音量"（实验，需实车验证；失败会静默降级）。
"""
import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
path = os.path.join(own, 'work', 'feiping', 'smali', 'com', 'autonavi', 'amapauto', 'jni',
                    'AndroidAudioControl.smali')
if not os.path.exists(path):
    sys.exit('AndroidAudioControl.smali not found')

START_HOOK = '    invoke-static {}, Lcom/dsheta/VehAudioBridge;->onTtsStart()V\n'
END_HOOK = '    invoke-static {}, Lcom/dsheta/VehAudioBridge;->onTtsEnd()V\n'

TARGETS = [
    ('.method public static playByTextToSpeech(Ljava/lang/String;II)V', START_HOOK,
     'VehAudioBridge;->onTtsStart', 'playByTextToSpeech'),
    ('.method public static playByAudioTrack(I)V', START_HOOK,
     'VehAudioBridge;->onTtsStart', 'playByAudioTrack'),
    ('.method public static stopTextToSpeech()V', END_HOOK,
     'VehAudioBridge;->onTtsEnd', 'stopTextToSpeech'),
    ('.method public static stopAudioTrack()V', END_HOOK,
     'VehAudioBridge;->onTtsEnd', 'stopAudioTrack()'),
    ('.method public static stopAudioTrack(Z)V', END_HOOK,
     'VehAudioBridge;->onTtsEnd', 'stopAudioTrack(Z)'),
]


def main():
    s = io.open(path, encoding='utf-8', newline='').read()
    changed = 0
    for sig, hook, marker, name in TARGETS:
        if marker in s.split(sig, 1)[-1] if sig in s else False:
            print('already patched: %s' % name)
            continue
        i = s.find(sig)
        if i < 0:
            print('missing method: %s' % sig)
            continue
        j = s.find('.locals', i)
        nl = s.find('\n', j)
        if j < 0 or nl < 0:
            print('no .locals for %s' % name)
            continue
        s = s[:nl + 1] + hook + s[nl + 1:]
        changed += 1
        print('patched %s' % name)
    if changed:
        io.open(path, 'w', encoding='utf-8', newline='').write(s)
        print('veh audio hooks inserted: %d' % changed)
    else:
        print('veh audio hooks already applied')


if __name__ == '__main__':
    main()
