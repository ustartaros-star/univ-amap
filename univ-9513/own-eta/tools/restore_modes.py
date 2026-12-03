import io
import json

base = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\work\feiping\assets\res\HmiRes'
cur_p = base + r'\MultipleScreen.json'
orig_p = base + r'\MultipleScreen.json.orig'

cur = json.load(io.open(cur_p, encoding='utf-8'))
orig = json.load(io.open(orig_p, encoding='utf-8'))

orig_modes = orig['Screens']['InstrumentPannelLarge']['Modes']
cur['Screens']['InstrumentPannelLarge']['Modes'] = json.loads(json.dumps(orig_modes))

io.open(cur_p, 'w', encoding='utf-8', newline='\n').write(
    json.dumps(cur, ensure_ascii=False, indent=2) + '\n')

d = json.load(io.open(cur_p, encoding='utf-8'))
ms = d['Screens']['InstrumentPannelLarge']['Modes']
print('restored Modes:')
for i, m in enumerate(ms):
    print(' ', i, m['Guide']['Map'], '/', m['Cruise']['Map'],
          '|', m['Guide']['Render'], '/', m['Cruise']['Render'],
          '|', m['Guide']['Ui'], '/', m['Cruise']['Ui'])
print('MapScaleConfig:', {k: v.get('MapScaleConfig') for k, v in d['MapConfigs'].items()})
