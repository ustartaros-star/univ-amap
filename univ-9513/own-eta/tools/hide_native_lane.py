import io
import json

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\work\feiping\assets\res\HmiRes\MultipleScreen.json'
d = json.load(io.open(p, encoding='utf-8'))
for k, v in d['UiConfigs'].items():
    if k.startswith('UiConfigLarge'):
        v['IsLaneVisiable'] = 0
io.open(p, 'w', encoding='utf-8', newline='\n').write(
    json.dumps(d, ensure_ascii=False, indent=2) + '\n')
for k, v in d['UiConfigs'].items():
    print(k, 'IsLaneVisiable=', v.get('IsLaneVisiable'), 'ViewTbtShowMode=', v.get('ViewTbtShowMode'))
