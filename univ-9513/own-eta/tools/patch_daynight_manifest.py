"""在 AndroidManifest.xml 里注册大灯联动服务与开机接收器（进程名必须是 com.wt.n2048）。"""
import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
path = os.path.join(own, 'work', 'feiping', 'AndroidManifest.xml')
if not os.path.exists(path):
    sys.exit('AndroidManifest.xml not found')

s = io.open(path, encoding='utf-8', newline='').read()
if 'com.dsheta.LampBridgeService' in s:
    print('daynight manifest already patched')
    sys.exit(0)

snippet = (
    '        <service android:name="com.dsheta.LampBridgeService" '
    'android:exported="false" android:process="com.wt.n2048"/>\n'
    '        <receiver android:name="com.dsheta.LampBootReceiver" '
    'android:exported="true" android:process="com.wt.n2048">\n'
    '            <intent-filter>\n'
    '                <action android:name="android.intent.action.BOOT_COMPLETED"/>\n'
    '                <action android:name="android.intent.action.LOCKED_BOOT_COMPLETED"/>\n'
    '            </intent-filter>\n'
    '        </receiver>\n'
)

idx = s.rfind('</application>')
if idx < 0:
    sys.exit('</application> not found')
s = s[:idx] + snippet + s[idx:]
io.open(path, 'w', encoding='utf-8', newline='').write(s)
print('daynight manifest patched: service + boot receiver (process com.wt.n2048)')
