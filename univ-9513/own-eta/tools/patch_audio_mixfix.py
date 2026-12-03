"""音乐共存修复（v268）—— 对齐交接包 v32 的修复

9.5 在 o6.requestFocusDefalutImpl（smali: o6.F）里新增了一条 TurboConfig 分支：
  durationHint==1（音乐共存）时读取 isMixTypeTogetherNeedRequestFocus；
  true  → 走 E() 请求 AUDIOFOCUS_GAIN，车机音频策略随即压低/暂停蓝牙音乐（"选了共存也压低"）
  false → 直接返回 1，不请求焦点（7.5 / 原车 5.0.7 的行为）
该开关由高德 TurboConfig（云端/渠道配置）下发，车机渠道可能为 true，导致共存失效。

本补丁：把该读取结果强制为 false（恒定跳过 E() 分支），并把日志串加上
"[DSH force=false]" 便于车机上确认补丁生效。
只影响"音乐共存"（durationHint==1）分支；压低/暂停分支原样保留。
"""
import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
path = os.path.join(own, 'work', 'feiping', 'smali', 'o6.smali')
if not os.path.exists(path):
    sys.exit('o6.smali not found')

s = io.open(path, encoding='utf-8', newline='').read()
if '[DSH force=false]' in s:
    print('mixfix audio coexist already patched')
    sys.exit(0)

# 在 F 方法内定位 :cond_3 的 TurboConfig 读取块
f_idx = s.find('.method public F(IIILandroid/media/AudioManager$OnAudioFocusChangeListener;)I')
if f_idx < 0:
    sys.exit('o6.F not found')
cond_idx = s.find(':cond_3', f_idx)
if cond_idx < 0:
    sys.exit(':cond_3 not found in o6.F')
start = s.find('invoke-static {}, Lzm;->d()Lzm;', cond_idx)
if start < 0:
    sys.exit('TurboConfig read not found')
end = s.find('move-result v0', start)
if end < 0:
    sys.exit('move-result v0 not found')
end += len('move-result v0')
old = s[start:end]
if 'Lzm;->Y' not in old:
    sys.exit('unexpected TurboConfig block: ' + old[:120])
new = 'const/4 v0, 0x0                     # v268: force false (mix coexist never requests focus)'
s = s[:start] + new + s[end:]

# 日志串加标记，车机上可确认
log_old = 'requestFocusDefalutImpl isMixTypeTogetherNeedRequestFocus:{?}'
if log_old in s:
    s = s.replace(log_old, log_old + ' [DSH force=false]', 1)

io.open(path, 'w', encoding='utf-8', newline='').write(s)
print('mixfix audio coexist patched (TurboConfig switch forced false)')
