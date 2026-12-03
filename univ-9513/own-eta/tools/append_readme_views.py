import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\README.md'
add = '''

## v167 / 调参 v24：仪表视野 + 中控视野（已实测生效）

### 结论（协议逆向 + 实机验证）

1. **仪表视野（副屏）**：走高德标准车机协议的原生 JNI
   `AndroidProtocolExe.setExternalScreenMapStatus(windowId=1001, level, mapMode=0, position=1)`，
   再调用 `setExternalScreenDynamicLevelLock(1001, true)` 锁定动态级别。
   - `level` 范围 **0~17**（17=最近/街道，5≈全国，0~4 与全国相同）；
   - **运行时立即生效**，无需重启高德；
   - 对应协议广播 KEY_TYPE=10104（参数 EXTRA_EXTERNAL_*），本模块内部直接调 JNI，避免广播时序问题。
2. **中控视野（主屏）**：走高德手机遥控协议的原生 JNI `doOperaMap(requestId, action, opera, value)`
   - `doOperaMap(0, 1, 3, N)`：缩到最远（N 足够大时 = 全国视图，约 level 4）；
   - `doOperaMap(0, 1, 0, N)`：一次放大 N 级；
   - 因此“绝对级别”实现为：先拉到全国，再一次放大 `目标-4` 级（约 3~5 秒）。
3. **仪表必须全屏**：`assets/res/HmiRes/MultipleScreen.json` 的
   `Screens.InstrumentPannelLarge.Modes[0]` 指向 `*Mode2`（1920x720 全屏），
   否则副屏只有 472x404 一小块。本版已改为 `Modes[0]=Modes[1]=Mode2`。
4. **旧方案作废**：`MapScaleConfig`（assets/sdcard/cJSON hook）实测对中控、仪表都没有效果，
   且 cJSON 覆盖钩子会导致启动闪退（v163 前的黑屏/闪退即此原因），已彻底停用。

### 面板与协议

- 调参 App「其它设置」两个滑条：**仪表视野级别 0~17**、**中控视野级别 0~17**；
  按钮：应用（立即生效）/ 视野恢复默认(15) / 读取当前。
- 控制广播（调参 App → 高德内模块）：
  `am broadcast -a com.dsheta.ETA_CFG -p com.autonavi.amapauto --es CMD views --ei inst 8 --ei main 12`
- 模块侧持久化：`dsh_eta_cfg.xml` 的 `lvInst` / `lvMain`；
  非默认值时，高德启动后 9s 自动应用（22s 再补一次仪表级别），重启后保持。

### 实测证据（1920x720 仪表副屏，全屏导航态）

- `univ-9513/shots/nav_cluster15.png`：仪表全屏导航、级别 15（街道，导航卡齐全）
- `univ-9513/shots/nav_cluster8.png`：同一导航中把仪表调到 8（省市级视野，导航卡不变）
- `univ-9513/shots/tuner_v24_after.png`：调参 App「其它设置」面板（仪表 5 / 中控 8）
- `univ-9513/shots/tuner_v24_cluster.png`：点「应用」后仪表立即变为 5（全国）
- `univ-9513/shots/restart_cluster.png`、`restart_main.png`：重启高德后自动恢复 5 / 8
- `univ-9513/shots/main_lv8.png`：中控主屏在导航中变为省市级视野（level≈8）

### 已知限制

- 中控视野应用时会有“先缩到全国再放大”的过程（约 3~5 秒），这是为了得到确定的绝对级别；
- 导航中高德自身的自适应缩放仍可能在某些时刻调整主屏级别（仪表有 lock，不受影响）；
- 仪表级别 0~4 视觉上都等于全国视野。
'''
s = io.open(p, encoding='utf-8').read()
io.open(p, 'w', encoding='utf-8', newline='\n').write(s + add)
print('appended', len(add))
