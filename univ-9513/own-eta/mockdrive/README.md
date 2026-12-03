# 模拟行驶 v5（com.mockdrive）

用模拟 GPS 驱动高德，让高德自动进入巡航/导航状态，用于验证卡片、车道、限速、服务区等显示。
在交接包 mockdrive 源码基础上增加了 **随机行驶** 模式，并修复了状态栏速度显示。

## 功能

| 模式 | 说明 |
|---|---|
| 自由巡航（从当前位置往前） | 从上次位置/当前定位出发，沿当前航向一直开 → 高德无路线时会**自动进入巡航** |
| 随机行驶（随机转向） | 每 3~8 秒随机转向（±20~85°，偶发掉头），转向按 45°/s 平滑过渡 |
| 直线行驶 | 从起点直线开到终点（可设速度/时长） |
| 跑路线文件 | 读 `/sdcard/Android/data/com.mockdrive/files/mockdrive_route.txt`（`lat,lon[,speed]`） |
| 跟随高德路线 | 跟着高德当前导航路线开（实验：靠剩余距离下降判断方向） |
| 速度 | 界面输入 km/h，±10 按钮；行驶中也能改 |

## 安装后的一次性设置

模拟定位需要把本应用设为「模拟位置信息应用」：

- 车机/模拟器：设置 → 开发者选项 → 模拟位置信息应用 → 选「模拟行驶」；
- 或 adb（雷电9 已 root）：
  ```
  adb shell appops set com.mockdrive android:mock_location allow
  adb shell pm grant com.mockdrive android.permission.ACCESS_FINE_LOCATION
  adb shell pm grant com.mockdrive android.permission.ACCESS_COARSE_LOCATION
  ```

高德侧建议打开「自动进入巡航」（无路线行驶时会自动进巡航）。

## 用法

界面：填速度 → 点模式按钮。

adb：
```bash
# 随机行驶 60km/h
adb shell am start -n com.mockdrive/.MainActivity --es mode random --ef speed 60

# 自由巡航 80km/h（从上次位置继续）
adb shell am start -n com.mockdrive/.MainActivity --es mode free --ef speed 80

# 直线：从 A 到 B
adb shell am start -n com.mockdrive/.MainActivity --es mode line \
  --ef lat1 29.84 --ef lon1 121.47 --ef lat2 29.87 --ef lon2 121.55 --ef speed 60

# 跑路线文件
adb shell am start -n com.mockdrive/.MainActivity --es mode file --ef speed 60

# 跟随高德当前导航路线（先在高德里开始导航）
adb shell am start -n com.mockdrive/.MainActivity --es mode follow --ef speed 40

# 行驶中改速度 / 改航向 / 停止
adb shell am broadcast -a com.mockdrive.CONFIG --ef speed 90 -p com.mockdrive
adb shell am broadcast -a com.mockdrive.CONFIG --ef heading 180 -p com.mockdrive
adb shell am broadcast -a com.mockdrive.STOP -p com.mockdrive
```

## 构建

```powershell
cd univ-9513\own-eta\mockdrive
powershell -NoProfile -ExecutionPolicy Bypass -File .\build_mock.ps1 -Version v5
# 产物 out\模拟行驶-v5.apk（keystore: mock.keystore / mock123 / 别名 mock）
```

依赖：本机 Android SDK（build-tools 36.0.0 + platforms/android-34）与 JDK（javac 21）。

## 实测（雷电9，2026-12-02）

- 随机模式 45km/h：系统定位 `dumpsys location` 显示 `gps ... vel=16.67 bear=... mock`；
- 高德自动进入巡航：左上角速度 48km/h、右键出现「巡航播报/3D车首」、显示 `S5杭甬高速`；
- 状态栏速度显示已修复（原来 free/random 模式下显示 0.0）。
