# Nav 9.5.0013 — 长安高德飞屏项目（统一入口）

自 2026-12-03 起，**所有高德（长安车机版 9.5.0.600013 飞屏包）相关的资源、代码、交付物都从本目录开始**。
旧工作区 `C:\Users\raozh\Documents\deepseek-harness\default-workspace` 只保留与本项目无关的内容（DiPlay、SoftLicense 等）。

## 目录结构

```
C:\Deepseek\Nav9.5.0013\
├─ univ-9513\                         # 主工程
│  ├─ own-eta\                        # 飞屏包 + 调参 App 源码/构建
│  │  ├─ src\com\dsheta\              # Java 模块源码（ETA/车道/视野/超速红边/日志等）
│  │  ├─ src-jni\                     # libdsheta.so 的 C 源码（inline hook 等）
│  │  ├─ tuner\                       # 调参 App 源码 + build_tuner.ps1
│  │  ├─ mockdrive\                   # 模拟行驶 App 源码 + build_mock.ps1
│  │  ├─ tools\                       # 构建期 patch 脚本、cap_display.ps1 等
│  │  ├─ work\feiping\                # apktool 解包树（高德原包修改入口）
│  │  ├─ out\                         # 构建产物（飞屏-ETA自绘-vNNN.apk 等）
│  │  ├─ build_own.ps1                # 飞屏包构建（UTF-8 BOM + CRLF，勿改）
│  │  └─ README.md                    # 模块变更记录
│  ├─ work\ / apk\ / tools\ / jadx\ / strings\ ...  # 逆向中间产物
│  └─ DSH车机高德-交接包-2026-11-30\    # 历史交接包
├─ 交付-视野调节-2026-12-02\            # 对外交付：APK + 说明文档 + 证据图
├─ _work\                             # 逆向/测试中间资源（反汇编、脚本、录屏、帧图，约 2.3GB）
├─ scrcpy\                            # 副屏 capture 用（cap_display.ps1 依赖）
├─ tools\                             # 通用 overlay/shot 小工具
├─ amap-cluster-cast.ps1              # 飞屏切换/集群投射脚本
├─ amap-cast-mode.ps1
├─ 仪表盘叠加.ps1 / 一键飞屏.bat / ...  # 一键脚本
└─ 长安高德-车机版-*.apk               # 历史基线 APK
```

## 常用构建命令（在本目录下执行）

```powershell
# 飞屏包（主交付）
cd C:\Deepseek\Nav9.5.0013\univ-9513\own-eta
powershell -NoProfile -ExecutionPolicy Bypass -File .\build_own.ps1 -Version vNNN
# 产物：out\飞屏-ETA自绘-西瓜版改-univ-vNNN.apk

# 调参 App
powershell -NoProfile -ExecutionPolicy Bypass -File .\build_tuner.ps1 -Version vNN
# 产物：out\高德仪表调参-vNN.apk

# 模拟行驶 App
powershell -NoProfile -ExecutionPolicy Bypass -File .\mockdrive\build_mock.ps1 -Version vNN
# 产物：mockdrive\out\模拟行驶-vNN.apk
```

## 安装 / 调试约定

- 模拟器：`LDPlayer9`（adb `emulator-5554`，1920×720 @280dpi，display 1 = 副屏/仪表，可见高度 610px）。
- 中文名 APK 偶发 `adb install` 失败 → 先复制成 ASCII 名（如 `out\vNNN.apk`）再装。
- 运行日志（回环日志）：`/data/local/tmp/nvalogs`（无权限时 `/sdcard/nvalogs`），最多 5 个文件 × 5MB。
  ```bash
  adb pull /sdcard/nvalogs .\nvalogs
  ```
- 副屏截图：`powershell -File univ-9513\tools\cap_display.ps1 -DisplayId 1 -Out xxx.png -Seconds 1`
- 调参控制广播：
  ```bash
  adb shell am broadcast -a com.dsheta.ETA_CFG -p com.autonavi.amapauto --es CMD logpath
  ```
- 交付前：APK/文档/证据图同步到 `交付-视野调节-2026-12-02\`，并更新 `交接-车道指引与飞屏进度-2026-12-02.md`。

## 版本约定

- 飞屏包文件名：`飞屏-ETA自绘-西瓜版改-univ-vNNN.apk`（前缀固定，`vNNN` 为版本号，从 v274 起）；调参 `vNN`；模拟行驶 `vNN`。
- 不改高德原包的 versionCode/versionName（仅文件名后缀区分）。
- 构建脚本 `build_own.ps1` 必须保持 **UTF-8 with BOM + CRLF**。
