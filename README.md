# univ-amap — 长安高德车机版 9.5.0013 飞屏项目

长安高德（Amap Auto 9.5.0.600013 车机版）飞屏 / 仪表叠加 / 一键飞屏工具组源码仓库。

## 仓库包含

| 目录/文件 | 说明 |
|---|---|
| `univ-9513/own-eta/` | 飞屏包主模块：Java 覆盖层（ETA/导航卡/服务区/限速/车道条/日夜/视野锁定/超速红边/回环日志）、JNI native 钩子（车道硬信号、引擎视野接口）、构建脚本 |
| `univ-9513/own-eta/tuner/` | 调参 App（视野锁定、红边、日夜、卡片等开关） |
| `univ-9513/own-eta/mockdrive/` | 模拟行驶 App（自由巡航/随机/直线均从当前位置；GPS 模拟） |
| `univ-9513/own-eta/tools/` | 构建期 patch 脚本、副屏截图 `cap_display.ps1` 等 |
| `univ-9513/cardrelay/` | 仪表卡中继工具源码 |
| `univ-9513/tools/` | 逆向/调试辅助脚本（disasm 扫描、导航控制、测量等） |
| 根目录 `一键飞屏.bat`、`仪表盘叠加.ps1`、`amap-cluster-cast.ps1` 等 | 一键飞屏 / 仪表盘叠加 / 飞屏切换工具组 |
| `dashboard*.png/jpg`、`gen_dashboard.py` | 仪表盘叠加素材与生成脚本 |
| `tools/` | overlay 探测/截图小工具 |
| `交付-视野调节-2026-12-02/*.md` | 交付说明文档（不含 APK/证据图） |
| 根目录 `*.md` | 逆向结论与技术文档 |

## 不包含（需本地准备）

- **高德原包 / 反编解包树**：`univ-9513/work/feiping/`（约 400MB，需用原版 9.5.0.600013 APK + apktool 解包生成）
- **构建产物**：`univ-9513/own-eta/out/`、`build/`、APK 文件
- **交接包**：`DSH车机高德-交接包-2026-11-30/`
- **测试/逆向中间资产**：`_work/`（反汇编、录屏、帧图，约 2.3GB）
- `scrcpy/` 可执行工具、真机/模拟器数据

## 构建

前置：Android SDK（build-tools 36 / platform 34）、NDK 28、JDK 21、Python 3、apktool；将高德原包解包到 `univ-9513/own-eta/work/feiping/`。

```powershell
cd univ-9513\own-eta
powershell -NoProfile -ExecutionPolicy Bypass -File .\build_own.ps1 -Version vNNN    # 飞屏包
powershell -NoProfile -ExecutionPolicy Bypass -File .\build_tuner.ps1 -Version vNN    # 调参
powershell -NoProfile -ExecutionPolicy Bypass -File .\mockdrive\build_mock.ps1 -Version vNN  # 模拟行驶
```

产物在 `univ-9513/own-eta/out/`（飞屏包文件名 `飞屏-ETA自绘-vNNN.apk`）。

## 一键飞屏工具组（Windows）

```powershell
.\仪表盘叠加.ps1        # 仪表盘叠加（需 dashboard.jpg 原图，见 gen_dashboard.py）
.\一键飞屏.bat          # 启动飞屏
.\三指切换.bat          # 三指切换飞屏/全屏
.\全屏.bat / .\关闭飞屏.bat / .\停止叠加.bat
```

副屏截图（LDPlayer / 车机 adb）：

```powershell
powershell -File univ-9513\tools\cap_display.ps1 -DisplayId 1 -Out xxx.png -Seconds 1
```

## 运行日志（排查用）

高德模块内置回环日志：`/data/local/tmp/nvalogs`（无权限回退 `/sdcard/nvalogs`），最多 5 个文件 × 5MB：

```bash
adb pull /sdcard/nvalogs .\nvalogs
```

## 版本约定

- 文件名后缀 `vNNN` 递增；不改高德原包 versionCode/versionName。
- 构建脚本 `build_own.ps1` 必须保持 UTF-8 with BOM + CRLF。

## 身份/发布

- Gitee 仓库：`https://gitee.com/jiuyueji/univ-amap.git`
- 提交身份固定：`jiuyueji <jiuyueji@user.noreply.gitee.com>`，推送使用 jiuyueji 账号。
