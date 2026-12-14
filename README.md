# univ-amap — 长安高德车机版 9.5.0013 飞屏 · 仪表叠加 · 调参工程

- Gitee 仓库：<https://gitee.com/jiuyueji/univ-amap>
- 适用高德：**车机版 9.5.0.600013**（包名 `com.autonavi.amapauto`）
- 当前版本：**飞屏包 v316** / **调参 App v52** / **模拟行驶 v8**
- 目标车型/场景：长安 UNI-V 等车机"中控 + 仪表副屏（Display 1）"双屏；仪表副屏可显示导航投屏/地图

> 本项目通过「原版 APK + smali 钩子 + 追加 dex + native 钩子库」的方式，给车机高德增加**自绘信息层**与
> **可实时调参**的能力，**不修改高德的 versionCode / versionName**，所有信息卡都是我们自己的悬浮层（overlay），
> 叠加在副屏（Display 1）最上层，因此可以盖在 DiPlay/投屏画面之上。

---

## 仓库包含（一个仓库，两个主工程 + 工具）

| 目录 | 说明 |
|---|---|
| `univ-9513/own-eta/` | **高德补丁工程（飞屏模块）**：Java 自绘层、JNI native 钩子、构建脚本、smali patch 工具；源码在 `src/`、`src-jni/`、`tools/` |
| `univ-9513/own-eta/tuner/` | **高德仪表调参 App（`com.dsheta.tuner`）**：给高德下发配置、实时调参、诊断 |
| `univ-9513/own-eta/mockdrive/` | **模拟行驶 App**：自由巡航/随机/直线，均从当前位置起步，用于台架/模拟器测试 |
| `univ-9513/cardrelay/` | 仪表卡中继工具（读取主屏卡片并转发/绘制，辅助实验） |
| `univ-9513/own-eta/tools/` | 构建期 patch 脚本（smali、清单、音频、字节码）、副屏截图 `cap_display.ps1` 等 |
| `univ-9513/tools/` | 逆向/调试辅助脚本（反汇编扫描、导航控制、像素测量等） |
| 根目录 `*.ps1` / `*.bat` | 一键飞屏、仪表盘叠加、飞屏/全屏切换等 Windows 工具 |
| `交付-视野调节-2026-12-02/*.md` | 各阶段交付说明与技术结论（不含 APK/截图） |
| `univ-9513/own-eta/README.md` | **详细开发/变更日志（v1 → v316，强烈建议阅读）** |

> 仓库**不包含**：高德原包 APK、反编解包树 `work/feiping/`（约 400MB）、构建产物 APK、
> 测试中间资产 `_work/`、录屏/帧图等大文件（见 `.gitignore`）。构建前需本地准备原包并解包。

---

## 一、对这个版本的高德做了哪些更改

### 1.1 注入方式（尽量不动高德原有业务代码）

1. **自启动入口**：在 `AndroidManifest.xml` 增加我们模块的 `ContentProvider`，高德进程启动时自动创建
   `EtaBootstrap`，不依赖高德界面/页面。
2. **smali 钩子**：在关键位置插入 `invoke-static` 调用我们的 Java 桥（导航广播、UI、车道、TMC、图标、
   日夜、音频等），原有逻辑继续执行。
3. **追加 dex**：把我们的 `classes3.dex`（Java 模块 + 桥）拼进 APK，并由高德自身 classloader 加载。
4. **native 钩子库 `libdsheta.so`**：内联/PLT 钩住高德 native 引擎接口（车道硬信号、地图视野、超速红边、
   图标映射、崩溃捕获、日志、设施图标解析等）。
5. **副屏悬浮层**：所有卡片都是 `displayContext = appCtx.createDisplayContext(Display 1)` +
   `TYPE_APPLICATION_OVERLAY` 的独立 Window，位置/尺寸/颜色由调参配置驱动，**不改高德自己的绘制**。

### 1.2 功能更改清单

| # | 功能 | 说明 | 主要实现 |
|---|---|---|---|
| 1 | **副屏自绘信息层** | 在仪表副屏（Display 1）创建独立 overlay 窗口，层级高于投屏画面，可自由摆放 | `EtaOverlay`/各 `*Overlay.java`、`WindowManager` |
| 2 | **ETA 卡** | 自绘「剩余距离 · 剩余时间 · 预计到达时间」，导航中显示、结束自动隐藏 | `EtaView`、`GuideBridge`、`NaviSignal` |
| 3 | **导航卡（表头）** | 主屏样式两行：当前转向 + 距离，第二行"随后 xxx 米 + 下下个转向"；转向图标使用**高德官方图标映射** | `NavCardView`、`TurnIcons`、`IconMap`、smali 钩 `GuideInfoCard/GuideBaseInfoCard::GetOfflineManeuverIcon` |
| 4 | **服务区预告卡** | 最多两个服务区：名称、距离、设施小图标（ASVG 解析），支持"建设中"等状态 | `ServiceAreaOverlay/View`、`SapaFacilities`、JNI `ds_facility_hook`/`ds_asvg_hook` |
| 5 | **限速道路卡** | 红圈限速 + 当前道路名称，样式对齐主屏；无限制时红圈动态隐藏，长路名截断处理 | `SpeedLimitOverlay/View`、smali 广播钩 |
| 6 | **车道指引卡** | 导航/巡航统一自绘车道卡：车道箭头、推荐车道高亮、分隔线；显隐跟随主屏车道面板硬信号；巡航不再被导航残留数据覆盖 | `LaneBarOverlay/View`、`LaneBridge`、`LaneSignal`、JNI `ds_lane_main_hook`、`patch_lane_hook.py` |
| 7 | **全程路况条** | 从 `AndroidProtocolExe.sendTmcSegment` 取分段路况（status/percent/distance + 总/已行驶），自绘全程路况条：白色描边、分段着色（0 蓝/10 灰/1 绿/2 黄/3 红/4 深红）、顶部为路况段、**白圆+飞镖车标随行程移动**；X/Y/W/H、车标背景/前景色可调 | `TmcBridge`、`RouteTrafficBarView/Overlay`、`patch_tmc_hook.py` |
| 8 | **主屏/副屏视野锁定** | 固定主屏与仪表地图的比例尺、俯仰角（导航/巡航不被自适应缩放拉回）；2.5s 看门狗持续纠偏 | JNI `ds_view_probe.c`、vptr 钩（`SetZoomLevel/SetPitchAngle/SetDynamicLevelLock`）、`NativeBridge` |
| 9 | **日夜模式** | 跟随车辆大灯（从车机 `com.wt.n2048` 进程读取灯光）或强制夜间时间段，应用到高德日/夜间模式 | `LampBridgeService`、`LampBootReceiver`、`patch_daynight_manifest.py` |
| 10 | **超速红边呼吸光** | 把主屏超速红边呼吸光镜像到仪表副屏（native 最终显示层） | `RedEdgeOverlay/View`、`OverspeedSignal`、JNI `ds_overspeed_hook` |
| 11 | **音频焦点/混音修复** | 车机音频服务协同：避免导航播报抢占/压低其它音源，修复混音行为 | `VehAudioBridge`、`patch_audio_focus.py`、`patch_audio_mixfix.py`、`patch_veh_audio.py` |
| 12 | **稳定性与诊断** | 崩溃捕获（信号处理、面包屑、多路径 dump、链式接管高德 DumpCrash）、回环日志（5×5MB）、启动安全模式、组件看门狗、IconMap ABI 修复 | `ds_crash_dump.c`、`ds_log.c`、`DshLog`、`patch_*`、`_work` 诊断记录 |
| 13 | **一键隐藏组件（不绘制）** | 调参一键让全部自绘组件停止绘制（投屏/巡航省资源），再恢复 | `OverlayControl`、各 Overlay `setSuppressed/detach` |
| 14 | **调参广播协议** | 调参 App ↔ 高德模块：`apply/query/state`、`hideall`、`viewlock`、`instlock`、日夜、红边、诊断等广播 | `EtaBootstrap` 广播接收器、`EtaConfig` |

### 1.3 明确不做 / 不支持

- **不修改高德 versionCode / versionName**（始终基于 9.5.0.600013 原包打补丁）；
- 不改变主屏原有 UI 布局/交互，只做副屏叠加与少量引擎参数锁定；
- **不开启"车道级导航"**：车机版引擎虽内置相关代码，但入口/云控开关/高精数据授权均未开放，
  本地 hook 无法真正打开（详见 `交付-视野调节-2026-12-02/车道级导航调研-2026-12-07.md` 与
  `全程路况条修正-v311-调参v52-2026-12-07.md` 相关记录）。

### 1.4 日志与排障

- 回环日志：`/data/local/tmp/nvalogs`（无权限时回退 `/sdcard/nvalogs`），`nva_1.log ... nva_5.log` 各 5MB，
  行首带日期时间与 tag（`DshEta/DshLane/DshView/DshCrash/DshLL/...`）：
  ```bash
  adb pull /sdcard/nvalogs .\nvalogs
  ```
- 崩溃捕获：`DshCrash` 输出信号、PC、模块+偏移，并写入多路径 dump；调参「其它设置→诊断」可跳过个别 native 钩子做隔离排查。

---

## 二、高德仪表调参 App（`com.dsheta.tuner`）功能

调参 App 与高德模块通过广播通信（高德侧 `EtaBootstrap` 接收），修改后**立即生效并持久化**；
每个组件页都有「应用 / 读取当前 / 恢复默认」，页面顶部有红字功能说明。

### 2.1 组件页与可调项

| 页面 | 可调项 |
|---|---|
| **ETA** | 显示开关；位置 X/Y；缩放；透明度；前景色；背景色 |
| **导航卡** | 显示开关；位置 X/Y；缩放；透明度；前景色；背景色 |
| **服务区** | 显示开关；位置 X/Y；缩放；透明度；前景色；背景色 |
| **限速道路** | 显示开关；位置 X/Y；缩放；透明度；前景色；背景色 |
| **车道指引** | 显示开关；位置 X/Y；缩放；透明度；自定义背景色（默认蓝底）；前景色（箭头/分隔线） |
| **全程路况** | 显示开关；位置 X/Y；宽度 W；高度 H；车标背景色；车标前景色（RGB 滑杆 + 色块预览；**滑杆松手自动应用**） |
| **其它设置** | 见 2.2 |

所有组件默认样式尽量对齐主屏；位置/尺寸超出可用区域会自动贴边/钳制。

### 2.2 「其它设置」功能

- **主屏视野锁定**：固定主屏比例尺（5.0~20.0，引擎上限 20）与俯仰角（0=不强制，10~89），导航/巡航中保持；
- **副屏视野锁定**：固定仪表比例尺（0~20）与俯仰角，导航/巡航中保持（进地库/3D 切换也会被看门狗纠偏）；
- **日夜模式**：
  - 跟随车辆大灯（开灯→夜间，关灯→白天）；
  - 强制夜间时间段（默认 17:30–08:00，可改开始/结束，勾选才生效）；
  - 「日夜恢复默认」；
- **副屏超速红边呼吸光**：开关，与主屏同步镜像；
- **诊断（崩溃排查，实验）**：可分别跳过「车道硬信号钩子 / 导航开始结束钩子 / 导航卡图标映射钩子」，
  重启高德生效，用于定位崩溃/兼容性问题；
- **一键隐藏组件（不绘制）**：左侧顶部常驻按钮，隐藏/恢复全部自绘组件（投屏/巡航省资源）；
- 「读取当前」读取高德侧当前持久化配置并回填滑杆；
- 应用/诊断操作会重启高德或提示重启（视改动类型）。

### 2.3 通信协议（调参 → 高德）

- 控制：action `com.dsheta.ETA_CFG`，`CMD = apply / query / reset / hideall / viewlock / instlock / ...`
- 状态回传：action `com.dsheta.ETA_CFG_STATE`（含各组件 X/Y/缩放/透明度/前景/背景/显示等）
- 并发安全：所有绘制在主线程；重复广播去抖；异常时保留上次有效配置。

---

## 三、构建

前置：Windows + Android SDK（build-tools 34+、platform 34）、NDK 28、JDK 21、Python 3、apktool；
将高德原包解包到 `univ-9513/own-eta/work/feiping/`（apktool 解包产物，仓库不含）。

```powershell
cd univ-9513\own-eta
powershell -NoProfile -ExecutionPolicy Bypass -File .\build_own.ps1 -Version vNNN     # 飞屏包
powershell -NoProfile -ExecutionPolicy Bypass -File .\build_tuner.ps1 -Version vNN     # 调参 App
powershell -NoProfile -ExecutionPolicy Bypass -File .\mockdrive\build_mock.ps1 -Version vNN  # 模拟行驶
```

产物在 `univ-9513/own-eta/out/`；飞屏包固定命名 `飞屏-ETA自绘-西瓜版改-univ-vNNN.apk`（vNNN 为我们的版本号，
**不改高德 versionName**）。构建脚本会依次执行：javac → d8 → smali patch（清单/导航/车道/TMC/音频/日夜等）
→ JNI 编译 → 拼包 → 签名 → zipalign。

副屏截图（LDPlayer/车机 adb）：

```powershell
powershell -File univ-9513\tools\cap_display.ps1 -DisplayId 1 -Out xxx.png -Seconds 1
```

---

## 四、目录结构（核心）

```
univ-amap/
├─ univ-9513/
│  ├─ own-eta/                     # 高德补丁工程（飞屏模块）
│  │  ├─ src/com/dsheta/           # Java：EtaBootstrap/各 Overlay/桥/TMC/日志/配置...
│  │  ├─ src-jni/                  # native 钩子：车道/视野/图标/超速/崩溃/日志/设施...
│  │  ├─ tuner/                    # 调参 App 源码（com.dsheta.tuner）
│  │  ├─ mockdrive/                # 模拟行驶 App 源码
│  │  ├─ tools/                    # 构建期 patch（清单/smali/JNI/签名工具）
│  │  ├─ build_own.ps1 / build_tuner.ps1
│  │  └─ README.md                 # 详细变更日志
│  ├─ cardrelay/                   # 仪表卡中继工具
│  └─ tools/                       # 逆向/调试脚本
├─ 交付-视野调节-2026-12-02/          # 各阶段交付说明（不含 APK/大图）
├─ *.ps1 / *.bat                   # 一键飞屏、仪表盘叠加等工具
└─ README.md
```

---

## 五、注意事项 / 已知限制

- **签名**：飞屏包使用项目内签名（`tools/amapfull.jks`）重签，安装前需卸载原版高德（签名不同）；
- **原包**：仅适用于高德车机版 **9.5.0.600013**，其它版本 smali/native 偏移不同，不可直接套用；
- 仪表副屏的可用区域按 **1920×720（可用高约 610）** 调校，车机实际可视区不同可在调参里改 Y；
- 模拟器（LDPlayer/houdini）与真车行为有差异，最终以真车为准；
- 服务区设施图标、车道级导航等能力受高德服务端数据限制，非本地可完全控制；
- 仓库只含源码/脚本/文档，构建产物与原包解包树需本地准备。

## 六、更多文档

- 详细开发与逐版本变更：`univ-9513/own-eta/README.md`
- 交付说明与问题复盘：`交付-视野调节-2026-12-02/`
- 逆向结论：根目录 `原生布局移植-最终结论.md`、`原生绘制-副屏信息卡-原生方案.md`、
  `视野调节-技术结论与交付-2026-12-02.md` 等

---

## 原版高德 APK（`original-rom/`）

仓库内 `original-rom/` 存放**原版高德车机版 9.5.0.600013 APK**，用于构建飞屏包（`build_own.ps1` 的 `-BaseApk`）。
Gitee 免费仓库单文件上限 50MB，而原包约 156.8MB，因此拆成 4 个分卷：

- `original-rom/amap-auto-9.5.0.600013-original.apk.part1` ~ `.part4`
- 合并：运行 `original-rom/合并原版APK.bat`，或
  `copy /b part1+part2+part3+part4 amap-auto-9.5.0.600013-original.apk`
- 原包 SHA-256：`de29283db05840661d92d50ddf34927b11ea006522770df3f09b7e3bdaec3c50`
  （大小 164,447,580 字节）；详见 `original-rom/README.md`。

## 下载最新版（Gitee Release）

在仓库「发行版（Release）」中下载最新版本附件：

- 飞屏包：`飞屏-ETA自绘-西瓜版改-univ-v316.apk`（因 Gitee 单个附件上限 100MB，拆为 `.part1/.part2` 两卷，
  下载后用同目录 `合并飞屏APK.bat` 或 `copy /b` 合并；SHA-256 见 Release 说明）；
- 调参 App：`高德仪表调参-v52.apk`（直接安装）；
- 另有 `安装说明.txt`、`合并飞屏APK.bat`。
