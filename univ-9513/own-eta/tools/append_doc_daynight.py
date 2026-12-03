import io

# 1) delivery doc
p = r'C:\Deepseek\Nav9.5.0013\视野调节-技术结论与交付-2026-12-02.md'
add = '''

---

## 追加（2026-12-02 第四轮）：日夜模式（跟随大灯 / 强制时段）

### 大灯怎么读（必须跑在 com.wt.n2048 进程）
- 反射 `android.car.Car`：
  - 只有 `createCar(Context, ServiceConnection)` 能拿到真 Car（传 null 会得到假 Car）；
  - 必须传真实的 `ServiceConnection`（用动态代理实现，不要阻塞等 `onServiceConnected`）；
  - `getCarManager("property")` → `getIntProperty(0x11400E10, 0)`；
  - 值：`1`=大灯开，`0`=关，`-1`=读不到。
- 本车机 CarService **只对进程名 `com.wt.n2048` 返回车辆属性**，所以服务在
  `android:process="com.wt.n2048"` 中运行（本包已注册 `com.dsheta.LampBridgeService` +
  `com.dsheta.LampBootReceiver`，开机自启）。
- 1 秒轮询，仅在变化时处理；读不到（-1）时不动作。

### 怎么让高德变日夜
向高德发标准广播（已实机验证）：
```
AUTONAVI_STANDARD_BROADCAST_RECV
  KEY_TYPE = 10048
  EXTRA_DAY_NIGHT_MODE = 1(白天) / 2(夜间) / 0(自动)
```
服务在状态变化时发送，另外每 20 秒重发一次，防止被高德刷回白天。

### 两项设置（相互独立，勾选才生效）
1. **跟随车辆大灯**：勾选后，大灯开→夜间，大灯关→白天；大灯读不到时不动。
2. **强制夜间时段**：勾选后，当前时间在区间内 → 忽略大灯，直接强制夜间；
   区间外则回落到“跟随大灯”（若勾选），否则恢复自动。默认 17:30–08:00，支持跨午夜。

### 实测（模拟器）
- 模拟器没有 `android.car`，服务会记录 `ClassNotFoundException: android.car.Car` 并继续跑
  （强制时段策略不依赖大灯，仍生效）；
- 强制时段设 10:00–12:00，11:05 实测 `daynight -> night(2)`，中控/仪表变夜间；
- 用调试广播注入大灯状态：
  `adb shell am broadcast -a com.dsheta.LAMP_SIM --ei lamp 1 -p com.autonavi.amapauto`
  → `night(2)`；`--ei lamp 0` → `day(1)`，界面在暗/亮主题间切换（见证据图）；
- 关闭两项后发 `auto(0)`，恢复高德自动日夜。

### 进程验证
`adb shell ps -A | grep n2048` 应看到 `com.wt.n2048`（服务已运行）；
日志标签 `DshLamp`。

### 交付物更新
- `飞屏-ETA自绘-v185.apk`（新增日夜服务/开机自启；视野、车道条同 v182）
- `高德仪表调参-v29.apk`（其它设置新增：跟随大灯、强制夜间时段 + 时间选择）
'''
s = io.open(p, encoding='utf-8').read()
io.open(p, 'w', encoding='utf-8', newline='\n').write(s + add)
print('doc appended', len(add))

# 2) own-eta README
p2 = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\README.md'
add2 = '''

## v185 / 调参 v29：日夜模式（跟随大灯 / 强制时段）

### 大灯读取（必须运行在 com.wt.n2048 进程）
- CarService 只对该进程名返回车辆属性，所以新增 `LampBridgeService`（`android:process="com.wt.n2048"`）
  与 `LampBootReceiver`（开机自启），由 build 时自动写入 AndroidManifest。
- 反射 `android.car.Car`：`createCar(Context, ServiceConnection)`（必须真实 ServiceConnection）→
  `getCarManager("property")` → `getIntProperty(0x11400E10, 0)`；1=开 0=关 -1=读不到。
- 1Hz 轮询，值变化才处理；-1 不动作。

### 应用到高德
`AUTONAVI_STANDARD_BROADCAST_RECV` + `KEY_TYPE=10048` +
`EXTRA_DAY_NIGHT_MODE`（1=白天 2=夜间 0=自动）。变化时发，另每 20s 重发防刷回。

### 两项独立设置
1. **跟随车辆大灯**：大灯开→夜间、关→白天。
2. **强制夜间时段**（默认 17:30–08:00，可跨午夜）：勾选且当前在区间内 → 忽略大灯强制夜间；
   区间外回落到跟随大灯（若勾选），否则自动。

### 调试
- 模拟器无 android.car，属正常；强制时段不受影响。
- 注入大灯状态：`am broadcast -a com.dsheta.LAMP_SIM --ei lamp 1 -p com.autonavi.amapauto`
- 日志 tag `DshLamp`；进程 `com.wt.n2048`。
'''
s2 = io.open(p2, encoding='utf-8').read()
io.open(p2, 'w', encoding='utf-8', newline='\n').write(s2 + add2)
print('readme appended', len(add2))
