"""车机协议车道数据（DriveWay）探针：
AndroidProtocolExe.sendDriveWayInfo(DriveWayData) -> LaneBridge.onDriveWayInfo(Object)

高德引擎在"主屏车道指引"更新时会通过 libhsl -> GAI_SendDriveWayInfoNotify -> libGAdaptor
回调 Java 的 sendDriveWayInfo，携带 isEnable + 每条车道的
number/laneBackIcon/extFlag/trafficLaneAdvised/trafficLaneExtendedNew/trafficLaneType。
"""
import io
import os
import sys

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
path = os.path.join(own, 'work', 'feiping', 'smali', 'com', 'autonavi', 'amapauto',
                    'jni', 'protocol', 'AndroidProtocolExe.smali')

SIG = ('.method public static sendDriveWayInfo('
       'Lcom/autonavi/amapauto/jni/protocol/data/DriveWayData;)V')
HOOK = '    invoke-static {p0}, Lcom/dsheta/LaneBridge;->onDriveWayInfo(Ljava/lang/Object;)V'
MARKER = 'LaneBridge;->onDriveWayInfo'

if not os.path.exists(path):
    sys.exit('AndroidProtocolExe.smali not found: %s' % path)

s = io.open(path, encoding='utf-8', newline='').read()
if MARKER in s:
    print('driveway hook already patched')
    sys.exit(0)
i = s.find(SIG)
if i < 0:
    sys.exit('sendDriveWayInfo signature not found')
j = s.find('.locals', i)
k = s.find('\n', j)
if j < 0 or k < 0:
    sys.exit('.locals not found in sendDriveWayInfo')
s = s[:k + 1] + HOOK + '\n' + s[k + 1:]
io.open(path, 'w', encoding='utf-8', newline='').write(s)
print('sendDriveWayInfo hook inserted')
