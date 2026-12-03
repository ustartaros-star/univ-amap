# AGENTS.md — Nav 9.5.0013（长安高德飞屏项目）

本目录是**高德相关项目的唯一根目录**（2026-12-03 起）。在此目录内做任何高德飞屏/调参/模拟行驶相关工作时遵循：

## 规则

1. **构建入口**
   - 飞屏包：`univ-9513\own-eta\build_own.ps1 -Version vNNN`（脚本必须保持 UTF-8 BOM + CRLF）
   - 调参 App：`univ-9513\own-eta\build_tuner.ps1 -Version vNN`
   - 模拟行驶：`univ-9513\own-eta\mockdrive\build_mock.ps1 -Version vNN`
2. **版本/命名**：飞屏包固定命名 `飞屏-ETA自绘-西瓜版改-univ-vNNN.apk`（前缀固定，`vNNN` 为版本号，从 v274 起递增）；不要改高德原包的 versionCode/versionName。
3. **安装**：中文名 APK 偶发 adb 安装失败 → 先复制 ASCII 文件名再 `adb install -r`。
4. **回环日志**：`/data/local/tmp/nvalogs`（无权限回退 `/sdcard/nvalogs`），保留 5×5MB；排障先 `adb pull`。
5. **交付**：新 APK/文档/证据图放入 `交付-视野调节-2026-12-02\`，并更新交接文档。
6. **模拟器**：LDPlayer9 `emulator-5554`，1920×720@280dpi；副屏 display 1（可见高度 610px，底部 110px 被饰板遮挡）。
7. **native 钩子**：模拟器（houdini）下偶发启动崩溃可接受（用户已确认）；真车 ARM 全功能。
8. 逆向/测试中间文件放 `_work\`；副屏截图用 `univ-9513\tools\cap_display.ps1`。

## 常用

```powershell
# 构建飞屏包
cd univ-9513\own-eta
powershell -NoProfile -ExecutionPolicy Bypass -File .\build_own.ps1 -Version v267
# 看运行日志目录
adb shell am broadcast -a com.dsheta.ETA_CFG -p com.autonavi.amapauto --es CMD logpath
adb pull /sdcard/nvalogs .\nvalogs
```
