import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\src\com\dsheta\EtaConfig.java'
s = io.open(p, encoding='utf-8').read()
s = s.replace('static volatile int limBgColor = 0xE61A1A1E;',
              'static volatile int limBgColor = 0xFF000000;')
old_load = '''            limBgColor = sp.getInt("limBg", 0xE61A1A1E);
            if (limBgColor == 0xFF0C0C10) {
                limBgColor = 0xE61A1A1E;   /* 旧默认迁移成主屏同款半透明底 */
            }'''
new_load = '''            limBgColor = sp.getInt("limBg", 0xFF000000);
            if (limBgColor == 0xFF0C0C10 || limBgColor == 0xE61A1A1E) {
                limBgColor = 0xFF000000;   /* 旧默认迁移成纯黑不透明 */
            }'''
if old_load not in s:
    print('MISS load block')
s = s.replace(old_load, new_load)
s = s.replace('        limBgColor = 0xE61A1A1E;', '        limBgColor = 0xFF000000;')
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('etaconfig patched')
