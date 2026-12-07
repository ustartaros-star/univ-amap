# 我们的 ETA 自绘模块（own-eta）

本目录是**独立实现**，不包含、不修改交接包的任何代码；交接包仅作为"协议知识"参考
（导航广播 KEY_TYPE=10001 的字段名）。

## 结构

```
own-eta/
  src/com/dsheta/         我们的 Java 源码（模块本体）
    EtaBootstrap.java     ContentProvider 自启动 + 注册导航广播接收器
    EtaOverlay.java       在副屏（Display 1）创建我们自己的悬浮层
    EtaView.java          自绘 ETA 卡（灰色半透明、圆角、自适应宽度、全白字）
  tools/                  构建工具（apktool/d8/apksigner/zipalign/android.jar/签名证书）
  tools/splice_add.py     把我们的 classes3.dex 追加进 APK
  work/feiping/           解包后的飞屏包工程（apktool 解包产物）
  build/                  javac/d8 中间产物
  out/                    最终产物 APK
  build_own.ps1           一键构建脚本
```

## 原理（全部是我们自己的实现）

1. `EtaBootstrap` 以 `ContentProvider` 形式声明在 AndroidManifest，高德进程启动时自动创建；
2. 在 `onCreate` 里注册 `AUTONAVI_STANDARD_BROADCAST_SEND` 接收器；
3. 收到 `KEY_TYPE=10001` 导航广播后解析 `ROUTE_REMAIN_DIS`（剩余米数）与 `ETA_TEXT`（到达时间）；
4. 剩余时间由"到达时间 - 当前时间"计算；
5. `EtaOverlay` 通过 `createDisplayContext(Display 1)` + `TYPE_APPLICATION_OVERLAY` 在副屏左上角
   添加我们自己的 View（与投屏同层、悬浮在最上层）；
6. `EtaView` 自绘：灰色半透明圆角底 + 全白粗体「剩余距离·剩余时间」+ 空档 + 全白「预计HH:mm到达」，
   宽度按文字测量自适应（信息长时自动变宽）。

## 构建

```powershell
# 解包（只需一次；work/feiping 已存在时可跳过）
java -Xmx6g -jar tools\apktool.jar d -f -o work\feiping <飞屏APK>

# 编译我们的 dex + 往清单加 provider（见 build_own.ps1 内的步骤）+ 拼包签名
powershell -File build_own.ps1
```

## 当前状态

- v1：ETA 卡在副屏**左上角**显示，验证图见工作区 `our-eta-v1-top-left.png`；
- 只在导航中显示（`TYPE==0` 且有剩余距离/到达时间）；
- 位置常量目前写在 `EtaOverlay.ensureAttached()`（12dp 边距），后续可做成可配置。

## v2：调参支持（「高德仪表调参」App）

### 高德侧（我们的模块，`src/com/dsheta/`）

- `EtaConfig.java`：配置读写（SharedPreferences 文件 `dsh_eta_cfg.xml`）
  - 字段：`etaX`(px)、`etaY`(px)、`etaScale`(0.4~3.0)
  - 默认值：20 / 20 / 1.0
  - `EtaBootstrap.onCreate()` 启动时 `EtaConfig.load()`；调参应用后 `save()` 并 `EtaOverlay.applyConfig()` 立即生效
- 控制广播协议：
  - 调参App -> 高德：action `com.dsheta.ETA_CFG`，extra `CMD` = `apply` / `query` / `reset`，
    apply 时附 `etaX`(int)、`etaY`(int)、`etaScale`(float)
  - 高德 -> 调参App：action `com.dsheta.ETA_CFG_STATE`，回传当前 `etaX`/`etaY`/`etaScale`

### 调参App（`tuner/`，包名 `com.dsheta.tuner`，应用名「高德仪表调参」）

- 三个滑条：X 偏移（0~1920 px）、Y 偏移（0~720 px）、缩放（40%~300%）
- 按钮：应用 / 读取当前 / 恢复默认
- 启动时自动 query 高德读取当前配置并回填滑条

### 构建

```powershell
powershell -File build_own.ps1    -Version v2   # 高德包（含调参支持）
powershell -File build_tuner.ps1 -Version v1   # 调参App
```

### 已验证

1. 调参App 点「应用」-> 高德日志 `ctrl: cmd=apply` -> `config saved x=300 y=120 scale=1.6`
   -> `config applied` -> 副屏卡立即移动到 (300,120) 并放大 1.6 倍；
2. 重启高德 -> 日志 `config loaded x=300 y=120 scale=1.6` -> 卡直接出现在该位置（无需重发）；
3. 调参App 启动 -> `已读取当前配置`，滑条自动回填 300 / 120 / 160。

## v3：ETA 内边距收窄 + 可用区域自动贴边 + 调参 App 左右布局

### 1) ETA 卡内边距
- 上下内边距 `14dp -> 6dp`（缩减一半以上），圆角 `10dp -> 8dp`；
- 卡高度随之明显变矮（缩放 1.0 时约 46px 高）。

### 2) 可用区域与自动贴边（兜底）
- 仪表可用区域定义为 **1920 x 610**（底部 110px 被车机饰板遮挡，常量 `TRIM_BOTTOM_PX=110`）；
- 每次数据更新/缩放变化/调参应用后，按"卡片实际尺寸"重新计算并钳制：
  `x ∈ [0, 1920-w]`，`y ∈ [0, 610-h]`，超出则自动贴边；
- **钳制只影响显示位置，不回写配置**：信息变短或缩放变小后会自动回到用户设定的位置；
- 实测日志：`cfg(1900,600) size(799x103) -> (1121,507) max(1121,507)`（右下角正好贴边不越界）。

### 3) 调参 App 改为左右布局
- 左侧：组件菜单（`ETA` 可用；`表头/车道指引/路口放大图` 为待开放占位），**可滚动**；
- 右侧：所选组件的参数面板 + 按钮（应用/读取当前/恢复默认），**可滚动**；
- 后续新组件 = 在 `CMP_NAMES/CMP_ENABLED` 增加项 + 增加对应参数面板即可。

### 4) 关于“改代码为什么要重装”
- 我们模块的代码是打进 APK 的 `classes3.dex`，Android 不能热替换已加载的类，
  所以**改逻辑/布局代码**必须重新生成 dex 并重装 APK；
- 重装用同签名的 `install -r`（车机覆盖安装）**不会丢配置**（SharedPreferences 保留）；
- **只改参数**（位置/缩放等）不需要重装：调参 App 广播即时生效并持久化。

## v4：导航卡（表头）显示 + 调参菜单改名

### 1) 导航卡（表头）自绘并显示
- 数据来源：导航广播 `KEY_TYPE=10001` 的
  `NEXT_ROAD_NAME`（下一道路名）、`SEG_REMAIN_DIS_AUTO`/`SEG_REMAIN_DIS`（分段剩余距离）、
  `ICON`/`NEW_ICON`（转向指令码）；
- 自绘内容：左侧转向箭头（按指令码绘制，覆盖 直行/左转/右转/左前/右前/左后/右后/掉头），
  右侧两行：剩余距离（粗体白字）+ 下一道路名（白字），灰色半透明圆角底、宽度自适应；
- 默认位置 (20,20)，缩放 1.0（暂未接入调参，菜单里仍是「待开放」）；
- 同样有 1920x610 可用区域自动贴边兜底。

### 2) 调参 App 菜单改名
- 「表头（待开放）」→「导航卡（待开放）」。

### 3) 实测日志
```
bc10001: ... nextRoad='云林东路' segDis=260 segAuto='260米' icon=3
nav card attached on display 1 (1920x720) x=20 y=20
```

## v5/v6：导航卡主屏样式 + 调参开放导航卡

### 导航卡样式（对齐主屏）
- 黑底（argb 235,6,6,8）、白字（距离粗体、路名同色白）；
- 内边距加宽：水平 13dp、垂直 8dp，圆角 9dp；
- 宽度仍按内容自适应（距离/路名任一变化即重新测量）。

### 调参开放导航卡
- 配置新增：`navX` / `navY` / `navScale`（默认 20/20/1.0）；
- 控制协议扩展：apply 同时下发 `etaX/etaY/etaScale` + `navX/navY/navScale`；
  query/state 同时回传两组；reset 两组一起恢复默认；
- 调参 App：「导航卡」菜单已开放（不再是"待开放"），左菜单点选后右侧显示导航卡的面板；
  支持 `am start ... --es select 导航卡` 直接打开该面板（调试/快捷入口）。

### 实测
```
config saved eta(20,110,1.0) nav(300,300,1.5)
nav config applied x=300 y=300 scale=1.5     ← 副屏导航卡立即移动并放大
```

## v19：导航卡使用高德官方转向图标（解决自绘不准）

### 结论
- 导航广播里的 `ICON` 只是转向**指令码**（int），没有图标位图；
- 官方图标在进程内回调对象 `GuideInfoProtocolData` 里：
  - `getTurnIconBitmap()` 在本路径为 null；
  - **`getOnlineIcon()` 返回高德官方箭头图标：标准 32 位 BMP（100x100，top-down）**，可解析为位图。
- 因此导航卡改为直接绘制官方位图，不再用指令码自绘近似箭头。

### 挂钩点（我们自己实现）
- `AndroidProtocolExe` 的 `dispatchGuideInfo` 在本版本未走，探测确认实际路径为：
  `oc.c(Ec)`（新协议每秒分发）→ Ec 子类 `oo` 持有字段 d = GuideInfoProtocolData；
- 在 `oc.c(Ec)` 入口埋一行 smali：`invoke-static {p1}, Lcom/dsheta/GuideBridge;->onOoInstance(Ljava/lang/Object;)V`
- `GuideBridge` 反射取字段 d → 取 `getOnlineIcon()` → 自写 BMP 解码器 → `NavCardOverlay.setIconBitmap()`；
- 调试用探针（ping/调用栈/单次 dump）在 v19 已全部移除，日志干净。

### 验证
```
DshEta: guide callback: com.autonavi.amapauto.jni.protocol.data.GuideInfoProtocolData
DshEta: official turn icon ready: 100x100
```
证据截图：`导航卡-官方转向图标(v19).png`（左转箭头与主屏官方图标一致）。

## v21：导航卡改成主屏样式两行（第二行"随后 xxx米"+下下个转向）

### 数据（导航广播 KEY_TYPE=10001 原有字段）
- 第一行：`NEXT_ROAD_NAME`、`SEG_REMAIN_DIS(_AUTO)`、官方图标位图（GuideBridge 解码 BMP）
- 第二行：`NEXT_SEG_REMAIN_DIS(_AUTO)` → "随后 xxx米"；
  `NEXT_NEXT_TURN_ICON` → 下下个转向指令码；`NEXT_NEXT_ROAD_NAME` 备用

### 渲染
- 第一行：高德官方图标（getOnlineIcon 的 BMP 解码）+ 剩余距离（粗体白字）+ 下一道路名；
- 第二行：小号转向图标（按 NEXT_NEXT_TURN_ICON 绘制）+ "随后 xxx米"；
- 黑底、白字、圆角、内容自适应、整体可缩放；第二行字号约为第一行的 72%。

### 限制
- 高德回调只给下下个转向的**指令码**（int），没有它的官方位图；
- 第一行图标是官方位图，第二行小图标目前用同一套指令码映射绘制（尺寸小）。

## v24：全部使用高德官方图标 + 修"随后"距离 + 无预测隐藏第二行

### 官方图标资源（关键发现）
- 高德 APK 自带按转向指令码编号的官方图标：`res/drawable/sou<code>_night.png`
  （140x140 源图，运行时按密度解码为 166x166；白色箭头，黑底卡片正合适）：
  - sou2=左转、sou3=右转、sou4/sou5=左前/右前、sou8=掉头、sou9=直行、
    sou50~sou69=环岛第 N 出口、sou0=终点旗 等；
- 我们的模块运行在高德进程内，直接用 `getResources().getIdentifier("sou<code>_night","drawable",包名)`
  加载**高德自己的图标**（TurnIcons.java），绝不再自绘箭头；
- 第一行图标优先级：官方在线位图（复杂路口 `getOnlineIcon()` BMP）> `sou<code>_night` 资源图标；
  第二行图标：`sou<nextCode>_night` 资源图标。

### "随后"距离修正
- 广播 `NEXT_SEG_REMAIN_DIS` 是"到第二个动作的累计距离"；
- 主屏"随后"= 两段相减：`NEXT_SEG_REMAIN_DIS − SEG_REMAIN_DIS`
  （例：341−231=110、371−231=140，与主屏一致）。

### 第二行隐藏逻辑
- 只有存在"随后 xxx米"预测时才显示第二行；
- 高德未提供下下段预测（无距离）时，整行隐藏（不再误显示终点旗等图标）。

## v26 / 调参 v7：透明度 + 前景色 + 背景色（ETA 与导航卡）

### 高德侧
- 配置新增（每个组件独立）：
  - `etaAlpha` / `navAlpha`（0-255，整体透明度）
  - `etaFg` / `navFg`（前景色：文字 + 图标着色，保持官方图标形状不变）
  - `etaBg` / `navBg`（背景色：卡片底色）
- 应用方式：
  - 透明度：`View.setAlpha(alpha/255f)`（整卡含文字/图标）
  - 前景色：文字 Paint 颜色；图标用 `PorterDuffColorFilter(fg, SRC_IN)` 着色（官方图标不变形）
  - 背景色：卡片圆角底 Paint 颜色
- 控制协议 apply/state 扩展：`etaAlpha/etaFg/etaBg/navAlpha/navFg/navBg`（颜色为 ARGB int）

### 调参 App（v7）
- 每个组件面板分两块：
  - 「位置与缩放」：X / Y / 缩放
  - 「透明度与颜色」：透明度滑条 + 前景色 R/G/B 滑条 + 色块预览 + 背景色 R/G/B 滑条 + 色块预览
- 读取当前配置时颜色/透明度/滑条全部回填；应用后高德立即生效并持久化。

## v27 / 调参 v11：路口放大图面板 + 示例块

### 调参 App（v11）
- 左侧菜单「路口放大图」已开放；
- 面板：X 偏移 / Y 偏移 / 缩放，以及「示例块」区块：
  - 按钮「显示示例块 / 隐藏示例块」：在副屏按当前 X/Y/缩放显示一个纯色块，用来核对位置与大小；
- 修复：切换组件面板时未清空旧控件引用导致点击「路口放大图」崩溃（NullPointerException），v11 已修复并验证无 FATAL。

### 高德侧（v27）
- 配置新增：`jctX` / `jctY` / `jctScale` / `jctDemo`（持久化）；
- `JctDemoOverlay`：副屏示例块（半透明蓝色圆角矩形），基础尺寸 472×342（与副屏 MapConfig 的 CrossView 一致），
  实际尺寸 = 基础尺寸 × jctScale；位置 (jctX,jctY)，超出 1920×610 可用区自动钳制；
- 说明：真正的路口放大图由引擎 CrossView 绘制（原生层控制，Java 无运行时接口），
  示例块用于先把位置/大小调好；要让引擎按这些参数绘制需要再动原生（可作为下一步）。

## 撤销：路口放大图功能已移除（v34 / 调参 v12）

按要求删除与"路口放大图/示例块/原生 CrossView 控制"相关的全部代码：
- 高德侧：删除 `JctDemoOverlay`、`NativeBridge`、JNI 库 `libdsheta.so` 及相关配置字段
  （jctX/jctY/jctScale/jctDemo）与控制协议字段、示例块绘制、引擎 CrossView 调用；
- 调参 App：移除「路口放大图」菜单与面板（含示例块按钮），保留 ETA / 导航卡 / 车道指引（待开放）；
- 已重新构建并验证：调参菜单只剩 ETA、导航卡、车道指引（待开放），无崩溃。

保留功能：ETA 卡、导航卡（官方图标两行）、透明度/前景色/背景色、位置/缩放、自动贴边、配置持久化。

## 调参 App v14：左侧菜单新增组件入口（仅菜单，面板后续实现）

菜单顺序：ETA、导航卡、服务区、限速道路、巡航车道、导航车道、全程路况、超速闪红、DPI设置。
- 目前仅 ETA、导航卡可点（有面板）；
- 服务区 / 限速道路 / 巡航车道 / 导航车道 / 全程路况 / 超速闪红 / DPI设置 显示为"（待开放）"，闭锁；
- 原「车道指引」按新拆分替换为「巡航车道」「导航车道」。

## v36 / 调参 v16：限速道路卡（红圈限速 + 当前道路）

### 主屏卡片来源
- 主屏"120 S5杭甬高速"是主屏 HMI（GFrame）原生绘制的限速卡，无法直接复用；
- 我们按同样样式自绘：左侧红圈限速数字，右侧道路名，黑底圆角。

### 数据来源
- 导航广播 KEY_TYPE=10001：`LIMITED_SPEED`（int）+ `CUR_ROAD_NAME`（如 S5杭甬高速）；
- 另在进程内回调（GuideBridge）里补充 `getLimitedSpeed()` / `getCurRoadName()`（巡航数据通路如可用则自动补充）；
- 有数据即显示，无数据自动隐藏；路名或限速变化宽度自适应。

### 渲染
- 红圈：圆环 + 白色限速数字；道路名白字；
- 黑底圆角、内边距随 scale、宽度按内容测量（限速位数、路名长度自适应）；
- 默认位置副屏底部居中区域 (760,500)，可用区域 1920×610 自动贴边；
- 调参 App「限速道路」面板：X / Y / 缩放。

### 实测
- 导航态（S5杭甬高速）副屏显示 `120 S5杭甬高速`；
- 调参应用 (400,420)/1.3 后卡片立即移动并放大，日志 `speed limit config applied x=400 y=420 scale=1.3`。

### 已知限制
- 高德当前版本在**巡航（非导航）态**未向 Java 侧推送限速/路名广播，故卡片实际在导航态出现；
  若需巡航也显示，需要再挖巡航数据通路（GuideInfoModel/AIDL 路径）。

## v37 / 调参 v17：限速道路卡改造

### 1) 样式对齐主屏
- 黑底白字（默认），红圈限速样式不变；
- 字号对齐主屏：限速数字 14dp 粗体、路名 14dp；红圈直径 25dp、圆环 2.6dp；
- 路名超长自动省略（不换行，同主屏）。

### 2) 中心点定位（调参语义变更）
- 调参 App 的 X/Y 改为 **卡片中心点** 坐标（面板文案 "X 中心 / Y 中心"）；
- 卡片宽度随内容（限速位数/路名长度）变化，每次刷新动态重算左上角：
  `left = centerX - width/2`，`top = centerY - height/2`，再钳制到 1920×610 可用区；
- 默认中心 (960, 520)（参考交接包"车标下方"的比例位置，约屏幕下方居中）。

### 3) 无限制时红圈动态隐藏
- `LIMITED_SPEED <= 0` 时只显示"道路名"，红圈不绘制、宽度自动收窄；
- 有限速时红圈+数字恢复。

### 4) 参考交接包
- 交接包 SpeedCard：黑底白字圆角卡、限速 20sp 粗体 + 路名 13sp、默认 topMargin = 父高×0.78（车标下方）；
- 数据同源：`GuideInfoProtocolData.getLimitedSpeed()/getCurRoadName()`（交接包挂在 dispatchGuideInfo 上）。

### 已知限制（与交接包差异）
- 交接包的车机版 APK 会在巡航时也持续 dispatchGuideInfo，所以它的卡片"上路就显示"；
- 我们的飞屏包实测巡航态没有向 Java 侧派发该数据（导航态才有），因此卡片目前导航态出现；
  若要巡航也显示，需要再挖巡航数据通路（原生/AIDL 方向）。

## v38 / 调参 v18：限速道路卡新增前景色/背景色/透明度

- 新增配置：`limAlpha`（0-255 整体透明度）、`limFg`（前景色，仅作用于**路名文字**）、`limBg`（背景色）；
- **限速红圈不参与前景色**：红圈与圆环始终保持红色，只有路名文字颜色变化；
- 默认样式：黑底白字（bg=0xFF0C0C10，fg=0xFFFFFFFF，alpha=255）；
- 已有"无限速时红圈动态隐藏"继续生效（实测本路段无限速 → 只显示路名）；
- 调参 App 限速道路面板新增「透明度与颜色」区块：透明度滑条 + 前景色 R/G/B（带色块预览）+ 背景色 R/G/B（带色块预览）；
- 实测：前景绿 + 背景蓝半透明（alpha150）在副屏生效，红圈在该路段因无限速自动隐藏。

## v41：修复限速卡"右侧留白"和"长路名截断/挤压"

参考交接包 SpeedBadge 的两个历史修复：

### 1) 右侧大量留白
- 路名先做 normalize：去掉零宽/不可见字符（\u200B~\u200F、\uFEFF、\u00A0、\u3000），
  这些字符"算宽度却看不见"是右侧留白的直接原因；
- 背景宽度改为按**实际绘制内容宽度**居中绘制，不再用窗口全宽；
- 卡片窗口在内容宽/高变化时强制 `updateViewLayout` 重排（新增 lastW/lastH 比较），
  避免"从有限速→无限速时窗口沿用旧宽度"。

### 2) 长路名截断/挤压
- 宽度统一按 `measureText`（推进宽度）计算，不再用墨迹宽度；
- 超宽先缩字号（最低 60%），仍超则 `ellipsize` 加"…"；
- 绘制阶段再按实际可用宽度兜底缩（最低 40%）/省略，绝不画出 View 边界；
- 最大宽度 = 屏宽约 62%（与交接包一致），避免卡片无限拉长。

### 3) 样式对齐主屏/交接包
- 限速牌改为白底圆 + 红圈 + 黑色加粗数字（与主屏一致），红圈颜色不参与前景色；
- 道路名默认白色加粗，前景色可调。

### 实测（testlim 调试广播）
- 120 + "S5杭甬高速"：白底红圈 + 黑字 120 + 路名，合理宽度；
- 限速变 0（无限速）：红圈自动隐藏、卡片立即收缩居中，无右侧留白；
- 26 字超长路名：完整显示、自动适配宽度，无截断挤压；
- 短路名"求精路"：卡片自动收窄。
- 调试入口：`am broadcast -a com.dsheta.ETA_CFG -p com.autonavi.amapauto --es CMD testlim --ei speed 120 --es road S5杭甬高速`

## v42：修复"无导航状态导航卡/ETA 仍然显示"

### 原因
- 超时隐藏任务 `HIDE_TASK` 只隐藏了 ETA，**没有隐藏导航卡**（退出导航后导航卡一直留在副屏）；
- 退出导航时如果高德**不再发任何 10001 广播**，超时任务也只会收掉 ETA，导航卡永远不消失。

### 修复
- `HIDE_TASK` 现在统一隐藏三张卡：ETA、导航卡、限速道路（超时 5 秒无数据）；
- 收到 `TYPE != 0`（导航结束）广播时，立即隐藏三张卡并取消超时任务；
- 重新进入导航后数据恢复会自动重新显示。

### 验证
- 导航中：三张卡正常显示；
- 发送导航结束广播（TYPE=1）：三张卡立即全部隐藏（截图 `无导航时卡片已隐藏(v42).png`）；
- 若高德直接停止广播：5 秒后超时任务统一隐藏。

## v46：看门狗兜底改为 2.5 秒（消除闪烁）

### 问题
- 高德导航广播在模拟器/实车偶发间隔 >1 秒（实测最大约 1.3s），1 秒超时会误判"无数据"把卡片隐藏，
  下一帧广播又显示 → 出现闪烁。
- 参考交接包方案：看门狗兜底 2.5 秒（NAV_IDLE_HIDE_MS = 2500），退出导航主要靠 TYPE 广播立即清理。

### 最终策略
- **退出导航（立即）**：收到 KEY_TYPE=10001 且 `TYPE != 0`（高德退出导航时 TYPE=2）→ 立即隐藏三张卡（ETA/导航卡/限速道路）；
- **兜底（2.5 秒）**：完全停发广播时，看门狗 2.5 秒无数据 → 隐藏三张卡；
- 重新导航/数据恢复 → 自动重新显示。

### 验证
- 导航中连续两次抓图：卡片稳定显示，无闪烁（v46_a/v46_b）；
- 退出导航：TYPE 广播到达即隐藏（测试：TYPE=1/2 广播 → 立即隐藏，随后真实导航数据会覆盖为重新显示）。

## v48 / 调参 v20：服务区预告卡（第一版：名称+距离两行）

### 已实现
- 副屏新增「服务区预告」卡：绿底白字、两行（服务区名 + 距离），中间分隔线，样式对齐主屏；
- 数据：广播 `SAPA_NAME/SAPA_DIST(_AUTO)` + `NEXT_SAPA_NAME/NEXT_SAPA_DIST(_AUTO)`；
  进程内回调 GuideBridge 的 `getSapaName/getNextSapaName` 作为补充；
- 无服务区数据自动隐藏；退出导航时随 ETA/导航卡/限速卡一起隐藏；
- 调参 App「服务区」面板：X 中心 / Y 中心 / 缩放（默认中心 210,330，主屏导航卡下方）；
- 调试入口：`am broadcast -a com.dsheta.ETA_CFG -p com.autonavi.amapauto --es CMD testsapa --es n1 慈城服务区 --es d1 23.5公里 --es n2 余姚服务区 --es d2 61.2公里`
- 日志：`sapa: name=... dist=... type=... num=...` 便于分析 SAPA_TYPE 含义。

### 待解决：服务区设施小图标
- 已确认广播里**没有**设施图标数据：Java 协议只有 `sapaName/sapaDist/sapaType/sapaNum`（NEXT 同理）；
- 主屏那排设施图标来自原生 `libAutoDice.so` 的在线 SAPA 服务（SAPAProvider 请求 + 解析 + 原生 HMI 绘制），Java 层不可见；
  交接包因此也只有"名称+距离"。
- 后续方案：
  1) 先拿主屏服务区卡截图 + `sapa:` 日志中的 SAPA_TYPE，验证它是否设施位掩码（若是，可本地映射官方小图标，成本低）；
  2) 若 SAPA_TYPE 不是设施掩码，则需要做原生 SAPA 数据钩子（patch libAutoDice 把在线设施数据导出给 Java，再按官方图标集绘制），成本较高。

## 主屏服务区卡调研（2026-11-30）

### 结论
- 主屏服务区卡（带设施图标行）由 **libautonavi.so 的 `hmi::CSAPAComponent`** 绘制；
- 图标数据来自原生 `bl::NaviFacility`：
  `hmi::CFillSAPAItem::convert(bl::NaviFacility&, scene::IGSceneItemServiceInfo::CSAPAInfo&)`
  `hmi::CFillSAPAItem::convertFacilityType(bl::NaviFacilityType&, int32_t&)`
  即设施类型在**引擎内存**里，通过 `bl::NaviFacilityType` 枚举转成场景卡图标；
- Java 协议（GuideInfoProtocolData / 广播 10001）只有 `sapaName/sapaDist/sapaType/sapaNum` + NEXT_SAPA_*，
  **没有设施列表**；libhsl 侧的 `TransFacilityType(bl::FacilityType)` 也只在 HMI→AL 导出路径使用；
- 因此：名称+距离（已完成 v48）；设施图标需要额外通道。

### 已加的诊断
- v48 广播解析日志：`sapa: name=... dist=... type=... num=... | next=...`
  用于验证 SAPA_TYPE 是否设施位掩码（若是，可本地映射官方图标，成本低）。

### 后续方案（若 SAPA_TYPE 不是掩码）
1. 原生钩子：patch libautonavi/libhsl，把 `bl::NaviFacility` 的设施类型导出到 app files 目录文本，
   我们的 Java 服务区卡读取并绘制官方设施图标（需从 cmb 资源提取官方图标 PNG）；
2. 或 hook `hmi::CFillSAPAItem::convertFacilityType` 记录类型，再结合服务区名称做映射。

## v52：模拟导航支持 + SAPA 深度数据挖掘（2026-12-01）

### 修复
- `TYPE=1`（模拟导航）现在也视为导航态：ETA/导航卡/限速/服务区卡在模拟导航中正常显示。

### 深挖结论（服务区设施图标）
1. 广播（10001）只有 `SAPA_NAME/SAPA_DIST/SAPA_TYPE/SAPA_NUM` + NEXT_*，`SAPA_TYPE=0`（不是设施位掩码），确认无设施信息；
2. 在线 SAPA 响应 JSON 已在进程内存中找到（通过新增的进程内存扫描 JNI）：
   `{"poiInfos":[{"basicInfo":{"name":"余姚服务区","poiId":...},"childInfos":[{"industry":"charging"...},{"industry":"dining"}...]}]}`
   设施行业词表：`charging / parking / gasstation / dining / other`；
3. 但主屏卡上的那排图标（卫生间/餐饮/维修/超市 [+品牌图标]）**不等于** JSON 的 childInfos，
   说明主屏设施位来自引擎 `bl::NaviFacility`（`hmi::CFillSAPAItem::convertFacilityType(bl::NaviFacilityType&, int32_t&)`），
   属于离线/引擎侧数据，Java 与广播均不可见；
4. 已尝试的钩子：`hsl::VRRouteImpl::OnObtainSAPAInfo`（vtable 替换成功但模拟导航路径不触发该函数，不是这条路径）。

### 新增工具（v52）
- JNI 进程内存扫描：`adb shell am broadcast -a com.dsheta.ETA_CFG -p com.autonavi.amapauto --es CMD sapascan --es name <关键字> --ei radius 4096 --ei hits 8`
  结果落盘 `/data/user/0/com.autonavi.amapauto/files/dsh_sapa_scan.bin`；
- SAPA 调试日志：`sapa: name=... dist=... type=... num=...`。

### 下一步（二选一/可都做）
A. 用在线 childInfos（charging/dining/gasstation/parking）绘制图标：数据已能取到，但与主屏图标集合不完全一致；
B. 继续深挖原生：hook `libautonavi` 的 `hmi::CFillSAPAItem`（需离线反汇编定位函数地址 + vtable/内联钩子），
   才能拿到主屏同款设施位（卫生间/维修/超市等）。

## v54：原生 HMI 钩子打通（方案 B，第一里程碑）

### 已定位（离线反汇编 libautonavi.so，靠入口 ALC 日志字符串反推函数起点）
| 函数 | 模块偏移 |
|---|---|
| `hmi::CFillSAPAItem::convert(bl::NaviFacility&, CSAPAInfo&)` | 0xb158a8 |
| `hmi::CFillSAPAItem::convertFacilityType(bl::NaviFacilityType&, int32_t&)` | 0xb219cc |
| `hmi::CFillSAPAItem::FillSAPAItem(...)` | 0xb21b54 |
| 设施类型 -> 图标 id 映射表 | 0x391570 = (0,1,2,0,3,2,4,4)，有效位掩码 0x17（类型 0,1,2,4） |

### 已实现（JNI 内联钩子，模拟器 ARM 翻译层下也生效）
- `convert` 钩子：dump 入参（768B）+ 出参 CSAPAInfo（768B），落盘 `files/dsh_sapa_convert.bin`；
- `convertFacilityType` 钩子：记录每次 type/out（当前观察到 type=0/out=0）；
- 安装命令：`adb shell am broadcast -a com.dsheta.ETA_CFG -p com.autonavi.amapauto --es CMD convhook`
- 统计命令：`convstats` / `facstats`。

### 待办（下一里程碑）
1. 扩大 dump（2~4KB）+ 跟随 CGString 指针，dump CSAPAInfo 内的名称/设施列表；
2. 用"有余姚行(5图标) vs 无图标行"对比反推设施数组偏移；
3. 把设施类型序列接入服务区卡绘制（配合官方图标资源）。

## v55：原生钩子数据采集（方案 B，第二里程碑）

### 采集能力
- `convert` 钩子升级：dump 输入 2KB + 输出 2KB + 安全跟随一级指针（/proc/self/maps 可读区间校验），append 到 `files/dsh_sapa_convert.bin`；
- `convertFacilityType` 钩子：实时记录 type/out（type→图标 id 映射表 0x391570 = (0,1,2,0,3,2,4,4)，有效掩码 0x17）。

### 已解析出的结构（CSAPAInfo，每行 0x88 字节一个条目）
| 条目内偏移 | 含义（已确认） |
|---|---|
| +0x00 | 设施类型/整型字段 |
| +0x08 | 名称 CGString 指针 ×2（UTF-16）+ 场景元素名（tio_2/speed_text3/t_unit） |
| +0x30 | 剩余距离（米，实测 35534=余姚 / 84352=绍兴） |
| +0x34 | 预计时间（秒） |
| +0x40 | POIID 指针（B023E05AOX / B023F0343Z） |
| +0x60/+0x68/+0x6c/+0x70 | 疑似设施数据区（待进一步解析） |
- 每行条目结构一致，两行=两个条目（stride 0x88）。

### 观察
- 主屏图标排（余姚：品牌图标+卫生间+餐饮+维修+超市；绍兴：无图标）对应的设施数组仍未定位到明确字段；
- 设施"拥堵变红"等动态状态应来自同一数据区（图标 id + 状态色），需继续 hook FillSAPAItem/场景设置层确认。

## v61：修复启动闪退 + 主屏设施图标绘制路径确认

### 闪退修复
- 原因：v59/v60 开机自动挂 ASVG 钩子，钩子未正确转发原函数返回值（parserAsvg 等有返回值），启动阶段图标加载时调用方拿到随机值 → 闪退；
- 修复：去掉开机自动挂钩（仅手动命令安装），并修正三个钩子的参数/返回值转发；v61 启动稳定（无 FATAL）。

### 主屏设施图标绘制路径（已确认）
- 图标资源键（元素 id）：`siv_bathroom` / `siv_gas_station` / `siv_charing_station` / `siv_maintenance` / `siv_atm` / `siv_restareas` / `siv_bg_food` 等；
- 图标数据：`libcmb_Common.so` type7 全部为 **ASVG 矢量图标**（1859 个，魔数 `ASVG`）；
- 主屏绘制调用：`GNS_FRAME::CGImageHelper::loadImageBufferFromSvgBufferAndInjectStyle(uint8_t* svgBuf, uint32_t len, const CGSize&, float, int, bool, const svgPaintData&)`（libGFrame 导出，偏移 0x3c9860）→ ASVG 矢量转 RGBA 位图；
- 运行时钩子已抓到实时 SVG 数据（服务区图标渲染时触发，长度 259~1419 字节）。

### 下一步
1. 把 loadSvgBuffer 钩子抓到的 SVG buffer 落盘；
2. 用 `parserAsvg` / `loadImageBuffer...` 在设备上渲染成 PNG，识别卫生间/餐饮/加油/维修/超市等图标；
3. 按 `convertFacilityType` 的 type→icon id 映射，在服务区卡上绘制官方设施图标。

## v72-v76：官方设施图标（ASVG 破译 + 卡片绘制 + 数据源探索）

### 已完成
- ASVG 矢量格式破译（magic + 大端 float 路径流），离线渲染器 `tools/asvg_render.py`；
- 官方设施图标匹配确认（与主屏截图逐形状对比）：
  - 4450=卫生间(WC)、5474=餐饮、8622=维修、6422=超市；4169/5305/6466/8873=品牌圆底；
- 图标已打包 assets：`dsh_icons/fac_0_wc.png … fac_3_shop.png`；
- 服务区卡支持设施图标行（名称下方、自适应高度/宽度/缩放），测试数据渲染已验证；
- 在线数据方案：JNI 安全提取进程内 `childInfos` JSON（process_vm_readv），Java 解析类别→图标（v75/v76）；
- 安全内存扫描：safescan(UTF-8) / safescan16(UTF-16)，坏页返回错误不崩溃。

### 已知限制
- 主屏设施图标来自引擎**离线数据**（慈城卡有 7 个图标时，内存中并无 childInfos JSON），在线 JSON 方案只在部分服务区（如余姚）可用；
- 原生钩子（convert/convertFacilityType 及图像加载）可通过广播安装，但动态安装到热函数会导致闪退，已从默认路径移除；
- 主屏图标 = 品牌 logo（网络图，多个）+ 卫生间/餐饮/维修/超市（离线设施位）。

### 下一步
- 受控冷启动只安装 convert 钩子（历史运行稳定），采集“慈城(有图标)/慈溪(无图标)”CSAPAInfo 对比，定位设施位字段并接入；
- 或先交付“在线数据可用时显示图标”的版本。

## v80：主屏卡被钩子污染问题修复 + 服务区数据过期修复

### 主屏卡固定"窦店"的原因
- 给 `FillSAPAItem` 打的内联钩子未把原函数返回值（x0）透传，调用方拿到脏返回，主屏自己的服务区卡停止刷新；
- 修复：所有内联钩子改为 uintptr_t 透传返回值；正式版本默认不安装任何钩子（仅调试命令可装）。

### 副屏服务区数据固定旧值的原因
- 高德广播 Intent 复用，新路线未携带 SAPA_* 字段时残留上一路线数据；
- 修复：路线切换（剩余里程突增 1.5km+）清空；服务区距离 > 剩余里程+3km 判残留丢弃；剩余里程下降但服务区距离不变 3 次判过期隐藏。

### 状态
- v80 稳定，主屏/副屏服务区名称与距离均能随路线更新；
- 主屏设施图标规则：**完整卡**（普通地图态）显示品牌 logo + 卫生间/餐饮/维修/超市图标；**紧凑卡**（路口放大态）不显示图标；
- 官方图标资源、ASVG 解码、卡片图标行绘制均已就绪，只差"每行设施位"数据接入。

## 突破：服务区设施数据来自「高速全程信息」页触发的在线 JSON

- 打开主屏服务区卡 →「高速全程信息」页时，高德才拉取 `childInfos` 在线数据（含各服务区设施：充电站/停车场/加油站/公共厕所/餐饮/维修/超市等）；
- 页面关闭后 JSON 仍在内存一段时间，可用 `process_vm_readv` 安全提取（本次已在 page_1.bin 中确认到完整 JSON 片段，basicInfo 名称带方向后缀如「象山服务区(甬莞高速东莞方向)」）；
- 当前 JNI 提取器对 象山服务区 仍返回 null（需修：名称是子串匹配没问题，问题在 JSON 提取的页读取/括号匹配，需加日志定位）；
- 设施类别→图标映射已就绪（公厕→WC 4450、dining→5474、维修→8622、超市→6422），品牌 logo 为网络图暂缺。

### 下一步
1. 给 nativeExtractSapaJson 增加失败日志（命中地址/起点/长度/名称校验），修正页边界读取；
2. 解析 JSON → 每行设施图标 id 列表 → 传给 ServiceAreaOverlay（已支持 int[] 设施参数）；
3. 验证：完整卡图标与主屏一致（紧凑卡无图标，主屏本来也不显示）。

## v90-v92：建设中改用 labelInfos（数据驱动）

- 解析 JSON 时读取 POI 的 `labelInfos`（数组或对象），`content` 含"建设中"即标记该行；
- 标记行不画设施图标，名字后画黑底红字「建设中」角标；
- 该字段仅异常服务区才有，解析必须判空（已用 optJSONArray/optJSONObject 判空）；
- 广播收到服务区名后每 8 秒重试提取 childInfos JSON，成功即缓存（按服务区名）。

### 尚未解决
- 关闭高德后新一轮导航再打开「高速全程信息」，副屏仍可能拿不到设施（提取失败原因待查，需加提取失败明细日志）；
- 服务区卡片闪烁：帧间窗口尺寸/位置变化，需固定窗口尺寸、减少 relayout；
- 设施数据目前依赖打开「高速全程信息」页触发拉取（需验证是否存在自动拉取，否则改离线引擎数据方案）。

## v93-v99：无钩子方案落地（服务区设施图标 + 建设中）

### 数据链路（最终方案，稳定）
- 广播 SAPA_NAME/NEXT_SAPA_NAME → 触发 childInfos JSON 提取（只读内存，`process_vm_readv`）；
- 提取优化：一次性大块读取 + 按实际读取长度做括号匹配 + 只扫描匿名内存（跳过 .so/jar 映射）+ 1 秒重试；
- 解析：按服务区名匹配 basicInfo.name；公厕→卫生间(0)、dining→餐饮(1)、维修→维修(2)、便利店/超市→超市(3)；
- `labelInfos.content` 含"建设中" → 该行显示黑底红字「建设中」，且不画设施图标。

### 稳定性修复
- 全局移除所有 HMI 原生钩子（FillSAPAItem/convert 等会破坏主屏渲染）；
- 设施数据"只增不清"：其它更新路径传 null 时不清空设施，修复图标行闪烁；
- 看门狗 2.5s→7s，修复暂停模拟导航时整卡闪烁；
- 副屏卡片软件层渲染。

### 已知限制
- 设施出现约为导航开始后 6~7 秒（等 高德自身拉取在线数据 + 内存扫描），非即时；
- 目前只映射 4 类设施图标（卫生间/餐饮/维修/超市），品牌 logo、充电/加油/停车图标尚未映射（图标资源可后续从 ASVG 集合补充）。


## v167 / 调参 v25：仪表视野 + 中控视野（已实测生效）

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
3. **仪表全屏**：`assets/res/HmiRes/MultipleScreen.json` 的
   `Screens.InstrumentPannelLarge.Modes` **保持原厂顺序**：
   `Modes[0]=*Mode1`（472x404 小屏）、`Modes[1]=*Mode2`（1920x720 全屏）。
   车机切“全屏导航”时请求索引 1，即全屏 1920x720。
   （2026-12-02 按用户要求已恢复原样，不再把两个都改成 Mode2。）
4. **旧方案作废**：`MapScaleConfig`（assets/sdcard/cJSON hook）实测对中控、仪表都没有效果，
   且 cJSON 覆盖钩子会导致启动闪退（v163 前的黑屏/闪退即此原因），已彻底停用。

### 面板与协议

- 调参 App「其它设置」两个滑条：**仪表视野级别 0~17**、**中控视野级别 0~17**；
  按钮（竖排在左侧）：应用（立即生效）/ 视野恢复默认(15) / 读取当前。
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


## v176 / 调参 v27：副屏车道条（位置/缩放/透明度/背景色可调）

### 车道条到底是什么

- 副屏自己的车道条是高德 native HMI（GFrame 的 `CGCustomCruiseTrafficLaneView` 一族），
  由 `UiConfigs.IsLaneVisiable` 控制显隐，**位置/尺寸/样式不可调**。
- 但主屏顶部那条车道指引是 **Java View**：混淆类 `hh`（继承 `nk` -> `ge` -> LinearLayout），
  公开构造 `(Context, int, int)`，公开方法 `t(int[] back, int[] front, int[] ext,
  boolean[] recommend, int, int, boolean isNavi)`，返回是否需要显示。
  可以 `new` 出来放到副屏的 overlay 里，绘制效果与主屏完全一致（箭头、推荐车道高亮都是官方资源）。

### 实现

1. **数据**：smali 挂钩 `AndroidWidgetNavi.onShowNaviLaneInfo` / `AndroidWidgetCruise.onShowCruiseLaneInfo`，
   以及 `se.setLaneInfo` / `nm.n` / `ob.l`（通用路径）→ `LaneBridge`，
   反射读 `LaneInfo.frontLane/backLane/extFlags/recommend`。
2. **绘制**：`LaneBarOverlay` 在 display 1 建全屏 overlay 窗口，反射实例化 `hh`，调用 `t()` 刷新；
   视图通过 `setX/setY` 定位、`setScaleX/Y` 缩放、`setAlpha` 透明度；
   背景取 `hh.getDriveWayContainer()` 内层容器，`laneBg=0` 时保留原生蓝底，
   非 0 时换成同色圆角矩形（GradientDrawable）。
3. **避免重复**：`MultipleScreen.json` 的 `UiConfigs.UiConfigLarge*.IsLaneVisiable` 已设为 0，
   关闭副屏原生车道条，由我们的 overlay 完全替代。
4. **防闪烁**：高德导航中会周期性回调 `onHideNaviLaneInfo`，早期版本跟着隐藏导致车道条 1~2 秒就消失；
   现在忽略该回调（只记日志），只有 空车道数据 / 退出导航 / 30 秒无数据 才隐藏。
   车道箭头内容变化时会自动刷新并续期。
5. **调参**：「车道条」面板：X 偏移、Y 偏移、缩放、透明度、自定义背景色（不勾选=原生蓝底）、显示开关；
   `laneX/laneY/laneScale/laneAlpha/laneBg/laneShow` 持久化在 `dsh_eta_cfg.xml`，应用立即生效。

### 实测

- 导航中副屏显示与主屏同款蓝底车道条（左转白 / 直行浅蓝 / 右转浅蓝）；
- 调参改 X=1100、Y=300、缩放 140%、透明度 150、背景色后，车道条立即移动/放大/变透明/换底色；
- 持续 16 秒以上不再消失；箭头内容随导航更新。

### 已知限制

- 车道条只在导航/巡航有车道数据时出现（与主屏一致）；
- 自定义背景会替换原生 9-patch 的细节（圆角/描边），只保留纯色+圆角。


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

## v231: 主屏车道指引硬信号（导航/巡航同步）— 2026-12-02

### 结论
- 主屏车道指引是 libautonavi.so 的 native HMI 组件（导航 hmi::CLaneInfoComponent / 巡航 hmi::CCruiseLaneInfoComponent），不是 Java View；
- 旧方案用的 AndroidWidgetNavi/Cruise.onShow*/onHide*LaneInfo 是桌面 widget/悬浮窗链路（libGAdaptor JNI），导航中不触发 → 之前无法同步；
- 硬信号：导航 hmi::OnTrafficLaneVisibleChanged(bool)（libautonavi 0x774618，由 CLaneInfoComponent::UpdateVisible 0x7733d0 计算并尾调）；
  巡航 CCruiseLaneInfoComponent::UpdateVisible()（0x6de860）里的 visible = allow(this+0x378) && has(this+0x379)。
- 导航 UpdateVisible 算法：view=this+0x258, allow=u8(this+0x380), has=u8(this+0x381), force1=u64(this+0x388), force2=u64(this+0x390)；
  visible = view && !force1 && !force2 ? (allow && has) : 不变（然后 view->SetVisible + 通知）。
- 车道数据入口（native）：hsl::GuideInfoExport::OnNotifyLaneInfo(ENDataReceiver, ENaviActiveType, const bl::LaneInfo&, const bl::TollGateInfo&)（libhsl 0xa0ea40，成员函数，x3=&bl::LaneInfo）。

### 实现
- 新增 src-jni/ds_lane_main_hook.c（编入 libdsheta.so）：启动后 2.5s 起自动重试安装 12 个内联钩子；
  硬信号 2 个 + 诊断（Show/Hide HMI、UpdateVisible、show/hide、OnNotifyLaneInfo）。
- 新增 src/com/dsheta/LaneSignal.java：native 回调 onNativeMainLane(kind,a,b)；
- LaneBarOverlay：硬信号控制显隐（显示立即、隐藏 180ms 防抖），内容仍走 LaneBridge 回调；
  clear()/hideOrDefer/HIDE_SOON 在硬信号=显示时不隐藏；钩子失败自动退回旧逻辑。
- 调试：CMD lanestats / lanehooks / lanedump；日志 tag DshLane。

### 实测（雷电9 + 模拟行驶）
- 导航、巡航下主屏车道条显隐与副屏 overlay 同步（<1s），箭头/复合箭头内容一致；
- 证据：交付-视野调节-2026-12-02/证据图/lane_sync_v231_navi_*.png、lane_sync_v230_cruise_*.png。

### 测试提示
- 巡航启动后等几秒速度起来高德才判定巡航；直线/随机行驶常开出路外，路外没有车道指引，等几秒回路上即可；
- 起导航：adb shell am start -a android.intent.action.VIEW -d 'androidauto://navi?sourceApplication=dsh&poiname=x&lat=29.8716&lon=121.5577&dev=0&style=2' -p com.autonavi.amapauto
## v240 + 调参 v30: 主屏视野锁定（比例尺/俯仰角，导航巡航固定）— 2026-12-02 第二轮

### 结论
- 主屏地图对象 = hsl::MapViewBaseImpl（libhsl.so），用 hsl::HSL::GetMapViewHandle(bl::MapEngineID=1) 取；导出函数可直接 dlsym。
- 对象 vptr = vtable 符号 + 0x10，接口偏移 = 符号偏移 - 0x10：
  vptr+0x328 GetZoomLevel() -> float；vptr+0x358 SetZoomLevel(float,boolx5,CameraOption*)；
  vptr+0x388 SetPitchAngle(float,boolx4,CameraOption*)；vptr+0x778 IsDynamicLevelLock()；
  vptr+0x780 SetDynamicLevelLock(bool,bool,bool)（关掉"动态级别"=自适应缩放）。
- 应用层还有 hsl::GuideLayerImpl::SetDynamicLevelLock(bool)（HSL::GetGuideHandle() 对象，vptr+0x58）。
- 级别 float：5=200公里，15≈200米（导航默认自适应），17≈50米，18≈25米，19~20=路口级；导航自适应在 15~18.3 间变化。
- 被拉回默认原因：hmi::CNaviComponentBase::AdjustGuideDynamicLevel()（libautonavi 0xc1a330）持续按车速/路口重算，
  加上引擎动态级别；CGVRCommon::OnTimerAutoScale 还会把 autoScale 重置 true。必须关动态级别锁并看守。

### 实现
- 新增 src-jni/ds_view_probe.c（编入 libdsheta.so）：锁定=两处 SetDynamicLevelLock(true)+SetZoomLevel+SetPitchAngle；
  700ms 看门狗补锁/补级别（巡航/切场景会清锁）；钩调整函数双保险；解锁恢复高德自适应。
- EtaConfig 新增 viewLock/viewLevel/viewPitch 持久化；调参 App v30「其它设置→主屏视野锁定」：开关+比例尺 5.0~22.0+俯仰 0/10~89。
- 广播：CMD=viewlock（--ei lock --ef level --ef pitch）、CMD=viewstats；日志 tag DshView。

### 实测（雷电9）
- 导航锁 17级/42°：30s+ 恒 17.000、dynLock=1、无漂移；解锁 1~2s 恢复自适应。
- 巡航锁 18级/42°：50米→25米、俯仰变平（看到远处），稳定保持；重启高德自动恢复。
- 证据：交付-视野调节-2026-12-02/证据图/viewlock_*.png。
## v244 + 调参 v35: 副屏（仪表）视野锁定 + 两处修正 — 2026-12-03

### 关键发现
- hsl::HSL::GetMapViewHandle(engineId) 枚举：engine 1 = 主屏地图，engine 5 = 副屏（仪表）地图，均为 hsl::MapViewBaseImpl（vptr=libhsl+0xd47f10）。
- 副屏可直接用同一套接口：vptr+0x358 SetZoomLevel(float)、vptr+0x388 SetPitchAngle(float)、vptr+0x780 SetDynamicLevelLock(bool,bool,bool)。
- 两屏俯仰角语义相反：主屏越小越平视（看天空），副屏越大越平视；副屏推荐 50~85。
- 副屏级别 0~22 实测均生效（20≈路口级特写）。

### 实现
- 新增 nativeInstLockSet(lock, level, pitch)：viewFindInstMapView() 先试 engine 5，失败扫描 engine 2..15；看门狗 700ms 纠偏+补动态级别锁，俯仰角低频补设；native 失败时退回外部屏协议（setExternalScreenMapStatus 1001）。
- 去掉「中控视野」doOperaMap 逻辑（被主屏锁定取代）；「仪表视野」并入副屏锁定面板。
- 修正「固定比例尺级别」滑杆区间：level=(progress+10)/2f（5.0~22.0）。
- EtaConfig 持久化 instLock/lvInst/instPitch；重启自动恢复。

### 测试（雷电9）
- 副屏：level 16/pitch 60 → 3D 天空可见、稳定 16.000；level 20 → 路口级；
- 主屏：level 18/pitch 42 → 25米比例尺、锁定；
- 重启高德：viewstats lock=1 lv=18，instStats lock=1 engine=5 lv=16 —— 均自动恢复。
## v249 + 调参 v36: 副屏超速红边呼吸光（主屏原效果镜像）— 2026-12-03

### 逆向结论（libhsl.so）
- hsl::GuideOperationImpl::UpdateNaviOverSpeed() @0x9d7e80：算 cameraOverSpeedType（0/1=超限速/2=超速20%+，speed>=limit*1.2）
  与 fullScreenOverSpeed（speed>=1.2*limit 或 avgSpeed>intervalCameraSpeed）；
- UpdateLimitCameraOverSpeed(type) @0x9d859c、SetFullScreenOverSpeed(bool) @0x9d8cb4：后者即主屏红边呼吸光开关
  （libCommon scene::CGSceneNaviSpeed*::setVisibleFullScreenOverSpeed）。
- 导航/巡航共用同一链路（naviType=2）。

### 实现
- 新增 src-jni/ds_overspeed_hook.c：钩上述 3 个函数，JNI 回调 OverspeedSignal（kind=1 type / kind=2 fullscreen / kind=3 状态）；
- 新增 RedEdgeOverlay/RedEdgeView：副屏 display1 overlay，全屏淡红罩+四边渐变（厚≈min(w,h)*0.13≈94px/720p，与主屏实测约100px对齐）+四角光晕，
  呼吸 1.3s；只覆盖 1920×610（底部110px饰板遮挡区不画）；900ms 防抖隐藏；
- 调参 v36「其它设置 → 超速红边呼吸光（副屏）」开关（EtaConfig.redEdge，默认开）。
- 模拟器调试：CMD=ovsinject（注入电子眼限速）+ CMD=ovsstats + CMD=rededge。

### 测试
- 导航 95km/h + 注入限速60：type=2、full=1，主屏原生红边出现，副屏同步红边呼吸（相位截图强度 244,164,169→245,138,140→241,197,201）；
- 巡航同样触发；开关关闭后立即消失且不再显示。
## v259 + 调参 v37: 启动偶发崩溃修复（houdini 安全模式）— 2026-12-03

### 定位
- tombstone：SIGSEGV(SEGV_ACCERR)、主线程、backtrace 全部在 libhoudini.so（雷电 ARM→x86 翻译器），故障地址在 libCommon 翻译代码区；
- 对照实验（同一模拟器，force-stop→启动×N）：
  - 原始 source.apk 0/8；v231(车道钩子) 3/10；v257(仅车道钩子) 1/8；v258(禁用 libdsheta) 0/8；
- 结论：native inline hook（代码热补丁）在 houdini 下偶发崩；真车 ARM 无 houdini。

### 修复（v259）
- NativeBridge 检测 /proc/self/maps 是否含 libhoudini：
  - houdini(模拟器) → houdini-safe：不加载 libdsheta、不 patch、不调引擎 native 接口；
  - ARM(真车) → arm-native：全部功能；
  - 调试强制开启：m broadcast -a com.dsheta.ETA_CFG -p com.autonavi.amapauto --es CMD nativeon --ei on 1（重启高德，可能崩，仅诊断）。
- 副屏超速红边 v256 起改纯 Java：GuideInfoProtocolData(curSpeed/limitedSpeed/cameraSpeed/cameraDist/cameraType)，
  fullScreen = limit>0 && speed>=limit*1.2 && cameraDist<=600m；不依赖 native。
- 实测：v259 连续 10 次冷启动 0 崩溃；副屏红边强制测试正常。

### 安全模式功能差异
- 车道条：回退内容驱动显隐（无主屏硬信号）；
- 主/副屏视野锁定：需 native（模拟器安全模式不生效，真车生效）；
- 其它（ETA/导航卡/服务区/限速/日夜/副屏红边）：正常。
## v262: 取消安全模式 + 副屏红边改为 native 最终显示层镜像 + 回环日志 — 2026-12-03

### 变更
- 取消 houdini 安全模式：native 始终启用（用户接受模拟器偶发启动崩溃，重启即可）。
- 副屏红边改为钩主屏红边最终显示层（实际 show/hide）：
  scene: CGSceneNaviSpeed / NaviSpeed3D / SimpleNaviSpeed / NaviSpeedCruise / UICmptCruise 的
  setVisibleFullScreenOverSpeed(bool)（libCommon: 0xe10534/0xe585dc/0xe6110c/0xd1d860/0xcb4068）；
  HMI: CNaviSpeedComponent::SetFullScreenOverSpeedHMI (libautonavi 0x786ff4)、
  CCruiseNaviSpeedComponent::UpdateFullOverSpeed (0xa7aa18)、CTBT/CGGuideInfo (0x77be60)；
  guide: SetFullScreenOverSpeed (libhsl 0x9d8cb4，调试注入) + UpdateLimitCameraOverSpeed (0x9d859c，浓度)。
- 修复"主屏不红副屏红"：guide 高频回调重置防抖 → 仅变化回调；未激活 scene 残留 true → activeScene 只认最近激活；
  HMI 交叉校验；防抖 250ms。
- 回环日志 ds_log.c：/data/local/tmp/nvalogs（不可写回退 /sdcard/nvalogs）5 文件×5MB 轮转，异步线程写；
  JNI nativeLog/logPath/logFlush；Java DshLog；未捕获异常写日志；命令 CMD=logpath/logflush。

### 验证
- hooks 安装 10/10（scene=5 hmi=3 + guide bool/type）；强制开关截图主/副屏同步；
- 录屏逐帧（8fps 抽样）主/副屏呼吸周期一致、ON/OFF 对齐（关闭沿 v262 起约 0.25s）；
- 日志落在 /sdcard/nvalogs/nva_1.log（模拟器 app 无权限写 /data/local/tmp，自动回退）。
## v263 + 调参 v38 + 模拟行驶 v8 — 2026-12-03

### 调整
- 默认值：副屏超速红边呼吸光=开；日夜跟随车辆大灯=开（EtaConfig 迁移 defaultsV2，只迁移一次）。
- 基准参考缩放：新增 RefScale（1920x720@280dpi，BASE_DENSITY=1.75）；EtaView/NavCardView/ServiceAreaView/LaneBarOverlay
  全部改为基准像素缩放（不再乘系统 density）；SpeedLimitView 原本就是基准。其它无 density 依赖（SpeedLimitView 仅日志打印）。
- 模拟行驶 App v8：
  - 删除 起点/终点 输入、钉住起点 按钮、固定点/直线A→B 相关 UI；
  - 直线行驶 = 从当前位置按当前航向直行（与自由巡航同一套"当前位置"起点逻辑）；
  - 随机行驶同样从当前位置开始；
  - 保留自由巡航/随机/直线/跟随高德/路线文件/速度控制/停止。

## v288～v291 + 调参 v39：巡航车道条改为导航同款自绘卡（共用全部自定义属性）— 2026-12-04

### 变更
- 巡航不再直接显示 `hh` 主屏车道面板（删除 `useHh` 分支）：`hh` 只作箭头渲染源（始终 GONE），
  导航/巡航统一由 `LaneBarView` 自绘（圆角底色 + 等宽格子 + 箭头 + 相邻分隔线）。
- 新增车道条**前景色 `laneFg`**（默认白）：亮箭头/分隔线用前景色；非推荐车道（半透明箭头）用
  "背景色压暗 42%"，纯黑/极暗背景自动 #585858，保证层次可见。
- 卡片高度固定 `CARD_H=115`（巡航单车道时 `hh` 面板会变成大方块，不再采用其高度）。
- 颜色即时生效：`collectLaneSprites()` 缓存原始箭头位图（copy），配置变化 → `applyConfig()` →
  `renderBar()` 重新着色，无需等下一次车道回调；`renderBar(false)` 不会把隐藏中的车道条强行弹出。
- `collectLaneSprites()` 支持非 ImageView 车道：`measure/layout` 后 `view.draw(Canvas)` 渲染成位图（v290）。
- 显隐防抖（v289）：导航中主屏 `OnTrafficLaneVisibleChanged` 会在 0/1 抖动，改为"最近 900ms 内有显示信号
  就不隐藏"（`lastShowSignalAt`/`HIDE_DELAY_MS`）；`onMainLaneShowEvent(navi)` 改用回调自带 navi 参数。
- 调参 v39「车道条」：新增「前景色（箭头/分隔线）」预览 + R/G/B；背景开关文案改为"不勾选=默认蓝底"；
  「恢复原生背景」改为「恢复默认背景」；提示文案改为"巡航与导航统一使用自绘卡样式…共用一套配置"。
- `EtaConfig.laneFg` 持久化（`dsh_eta_cfg.xml`）；广播 `CMD=apply` 增加 `laneFg`，`CMD=query` 回传。

### 验证（LDPlayer9 1920×720@280dpi，display 1）
- 巡航（直线 40km/h）：副屏自绘蓝底白箭头卡，样式与导航一致，不再出现复制主屏面板的方块；
- 导航（红军营东路）：4 车道自绘卡（左转/直行×2/右转汇入）与主屏车道条一致；
- 调参前景=黄/背景=黑/X=1200/Y=500/缩放 110%：立即生效；恢复默认后 (900,97) 蓝底白箭头；
- 已知限制：个别巡航路口的"未划线"文字车道在 `hh` DriveWay 容器里没有对应子 View，自绘卡会少几格
  （用户确认暂不处理）；车道内容仍走原 Java 回调（与 v287 相同）。

## v292/v293 + 调参 v40：限速卡对齐主屏 + 调参颜色预览修复 — 2026-12-04

### 调参 v40
- 修复「服务区 / 限速道路」面板拖动前景色/背景色滑杆时颜色预览块不刷新：
  这两个面板的 SeekBar 监听只调了 `captureCurrent()` + `syncLabels()`，补上 `updatePreviews()`；
  （ETA/导航卡面板本来就有，所以只有这两个面板不刷新。）
- 实测：限速道路前景 R 255→151 预览变青、背景 R 0→188 预览变红；服务区同样生效。

### 飞屏 v292/v293：限速卡按主屏实测基准重做
- 主屏 1920×720 逐像素量取：卡片高 **58**、红圈直径 **50**（上下左右内缩 4）、圈线 **4px #FF413A**、
  数字 **25px 常规体**（字高 16）、路名 **27px 常规体**（字高 25）、圈-路名间距 **16**、右侧留白 **18**；
- `SpeedLimitView` 重写常量：`BASE_H=58`、`BASE_INSET=4`、`BASE_GAP=16`、`BASE_PAD_RIGHT=18`、
  `ROAD_SIZE_RATIO=0.47`、`SPEED_SIZE_RATIO=0.50`、`RING_RATIO=0.08`；
  红圈直径 = 卡高 - 2×内缩，数字/路名改常规体（`setFakeBoldText(false)`）；
- 改前：卡高 56、红圈贴边 56、圈色 #E01B1B、数字粗体 29、路名粗体 37；
- 验证：`speedcard measure w=227 h=58 circle=50 text=27`，主屏实测 `229×58 / 圈 50`，截图对比一致；
- 说明：主屏限速卡另有紧凑变体（同高同圈、路名约 13px、卡宽 ~156，见于路线全览/非引导状态），
  本版按导航引导态常规卡片对齐，暂未适配紧凑态。

## 记录：全程路况细条隐藏试验（失败，代码已移除）— 2026-12-04

- 假设：真车仪表全屏导航（Mode2）右侧细长全程路况条 = CrossView 进度条，
  厚度由 `hsl::MultiScreenService::SetCrossViewProgressBarHeight`（libhsl `0xc98324`）控制；
- 试验（v297/调参 v42）：在该函数上装钩子强制高度（0~20 可调）+ 启动主动下发；
- 真车实测：钩子确实被 HMI 调用（日志 `CVBAR engine=5 orig=10 -> 1`），但**可见细条完全没变化**
  （0/1/加宽都无效）→ 该 API 控制的不是这条可见细条，方案无效；
- 已全部移除（v298 = v293 基线，调参 v43 = v40 基线），记录见交付目录
  《全程路况细条隐藏-试验失败与移除记录-2026-12-04.md》；
- 遗留：若以后要做，需 HMI 控件级隐藏（重新定位 `pb_navi_progress_bar`/GuideInfoCard 内部子控件）；
  自绘数据链路（`AndroidProtocolExe.sendTmcSegment`，分段 status/percent/distance + 总/剩余/已行驶）已验证可用。
- 另：2026-12-04 晚车机两次崩溃（导航搜索时、到达结束导航语音未完卡死后），我方日志无 Java 堆栈；
  20:39 那次所在包不含本试验代码 → 与本试验无直接证据关联；待 AMap 崩溃堆栈进一步定位。

## v302：车机崩溃根因修复（IconMap 钩子 ABI）— 2026-12-04 深夜

### 根因
- 今天上午 v276–v287 加入的「导航卡图标映射」钩子，把 `libCommon` 里的
  `GuideInfoCard::GetOfflineManeuverIcon(int icon, int roundabout, int& resId)`
  （**静态函数**：x0=icon, w1=roundabout, x2=&resId）误按成员函数转发
  `(this, icon, roundabout, out)` → x2 变成 roundabout、x3 变成垃圾；
  原函数在 +0x8C 执行 `str w9,[x20]`（x20=x2）时必崩。
- 触发时机：导航卡图标刷新（导航开始/结束、到达目的地、立即到达场景）。
- 证据：高德自带 DumpCrash 的 native 堆栈
  `#00 libCommon GetOfflineManeuverIcon+140 ← #01 libdsheta iconCommon+64 ← #02 libCommon UpdateManeuverIconData+1384`
  （线程 gframe.qworker / MainScreen）。
- 昨晚 v274 没有该钩子，故没有此问题；v298/v297（含全部上午改动）均有。

### 修复
- `ds_iconmap.c`：改为静态 ABI 原样转发 x0/x1/x2，转发后只读 `*(int*)x2` 记录结果；
  `GuideInfoCard` / `GuideBaseInfoCard` 两处都修。
- 顺带修复诊断转储：app 私有目录落盘回退、maps 流式解析、崩溃后强制终止（避免线程假活）。

### 诊断能力（v299 起保留，默认不影响功能）
- `native crash` 转储：`/sdcard/nvalogs/crash_native.log` 或
  `/data/data/com.autonavi.amapauto/files/crash_native.log`
  （信号/fault/线程/pc 库+偏移/最近 96 条面包屑）；
- 调参 v44「诊断：崩溃排查」可 A/B 跳过车道/导航信号/图标映射钩子（`CMD=dbgflag`）；
- 高德自身崩溃报告（含 native backtrace）：
  `/sdcard/Android/data/com.autonavi.amapauto/files/amapauto9/Log/dumpcrash/`。

### 验证（模拟器）
- 同一调用路径（`GuideInfoCard icon=55`，gframe worker 线程）：修复前必崩，v302 正常返回；
- 导航开始/近目的地/远目的地多轮测试 pid 稳定、无 IconMap 相关崩溃；
- 人为 SIGSEGV 验证：转储文件写出、进程正常终止（后又自动拉起）；
- 模拟器仍有偶发高德插件加载崩溃（`libautonavi SetMixLibraryPath ← CGUIPluginLoader::loadPlugin`），
  属 houdini 环境问题，与本模块无关。

## 调参 v45：车道条改名「车道指引」+「恢复默认」一键恢复全部车道设置 — 2026-12-04

- 面板名与所有文案「车道条」→「车道指引」（勾选项「显示车道指引」、诊断说明等）；
- 车道指引面板底部按钮「恢复默认背景」→「恢复默认」：一键把车道指引**所有**设置恢复默认并只下发车道字段
  （其它组件不受影响）：
  - 显示=开、X=900、Y=97、缩放=1.0、透明度=255（100%）、背景=默认蓝底（30,99,216 预览）、前景=白色；
  - 默认值与 `EtaConfig` 的 `DEF_LANE_*` 一致。
- 验证：广播把车道配置改成 X=1234/Y=555/缩放1.6/透明度100/背景0xFF112233/前景0xFF445566，
  点「恢复默认」后 prefs 回到 X=900/Y=97/1.0/255/bg=0/fg=0xFFFFFFFF，UI 预览同步复位。

## 调参 v46：每个组件名下方加红字功能说明 — 2026-12-04

- ETA / 导航卡 / 服务区 / 限速道路 / 车道指引 五个组件内容页，在组件名（24sp 白色粗体）下方
  新增一行说明文字（19sp 红色 0xFFFF4D4F，略小于组件名）：
  - ETA：在仪表盘中显示导航的到达信息，预计到达时间，预计剩余里程，只有在导航状态仪表盘才会显示
  - 导航卡：在仪表盘中显示下一道路方向及下下一道路方向预测，只有在导航状态仪表盘才会显示
  - 服务区：在仪表盘中显示最多两个服务区信息，服务的设施会略晚一点出现，只有在导航状态仪表盘才会显示
  - 限速道路：在仪表盘中显示当前道路的限速与当前道路的名称信息，在巡航和导航状态下均会显示
  - 车道指引：在仪表盘中显示当前道路的车道信息，巡航状态下只有车道信息，导航状态下会高亮推荐车道，
    只有在有多车道的路段会显示，与中控一致
- 「其它设置」页无说明（按需求）。

## v303 + 调参 v48：一键隐藏组件（不绘制，省资源）— 2026-12-05

- 背景：组件是挂在副屏（display 1）的系统悬浮窗（TYPE_APPLICATION_OVERLAY），接 DiPlay 投屏时
  会盖在投屏画面上（overlay 层固有层级）。按用户选择实现"调参一键隐藏"。
- 调参 v48 左侧顶部常驻按钮：「一键隐藏组件（不绘制）」↔「恢复绘制（显示全部组件）」。
- 隐藏 = 立即 `removeViewImmediate` 移除 5 类悬浮窗（ETA/导航卡/服务区/限速/车道指引），
  且各 overlay 的 `ensureAttached/update/render` 短路，不做布局/绘制/位图处理；
  恢复后下一次数据自动重新挂载，无需重启高德。
- `EtaConfig.overlayOff` 持久化（重启仍隐藏）；广播：`CMD=hideall --ei on 1/0`；
  日志关键字 `overlay hidden(no-draw)=true/false`；状态回传 `overlayOff`（调参按钮双向同步）。
- 新增 `OverlayControl.java` 统一挂起/恢复；5 个 overlay 类加 `setSuppressed/detach` 与入口短路。
- 模拟器验证：窗口数 20→14、恢复自动 attach、重启保持隐藏、按钮状态同步；含 v302 崩溃修复。

## v304 + 调参 v49：修复"隐藏再恢复后副屏大块蓝色矩形" + 按钮黑字 — 2026-12-05

- 原因：一键隐藏时 LaneBarOverlay.detach() 未清理车道条缓存，恢复后 showBar() 把未初始化的 barView
  显示出来（异常尺寸约 1920x720），而 LaneBarView.onDraw 先画整块蓝底再判断内容 → 出现大片蓝色。
- 修复：detach() 清全部缓存；showBar() 仅 laneCount>0 才显示；onDraw 空内容不画背景、
  异常尺寸(>2400x420)跳过绘制并告警；lanetree 改 dump 整个窗口树。
- 调参 v49：一键隐藏按钮文字改为黑色。
- 验证：导航中 4 轮隐藏/恢复，副屏蓝色像素统计 0（修复前约 42% 画面）。

## v305：崩溃捕获增强（2026-12-05）

- 背景：11:20 模拟器崩溃无任何堆栈（无 tombstone、高德 DumpCrash 无新报告、我方转储未触发）；
  复现时抓到的是 `libautonavi+0x1592b8`（gframe.qworker4，高德 CGUIPluginLoader 插件加载崩溃，
  历史多次同地址），崩溃时我方组件尚未工作 → 更像 houdini 环境问题，不是我方代码。
- v305（功能不变，只加诊断）：
  - 保存并**链式调用**被替换的上一个信号处理器（高德 DumpCrash），两边报告都不丢；
  - 启动后 6/20/60s 及之后每 60s **重装信号处理器**，防高德上报器覆盖后我们失效；
  - 转储同时写 app 私有目录 + /sdcard/nvalogs 多个路径；
  - 崩溃时额外 logcat 打一行 `NATIVE CRASH sig=… comm=… pc=… 模块+偏移`。
- 若再崩：`/sdcard/nvalogs/crash_native.log`、dumpcrash 新文件、或
  `adb logcat -s DshCrash | findstr "NATIVE CRASH"`。

## v306：日志日期 / 仪表视野锁定(pitch) / 巡航车道 三问题修复 — 2026-12-06

1. **日志加日期**：`ds_log.c` 行首 `HH:mm:ss.SSS` → `yyyy-MM-dd HH:mm:ss.SSS`，跨天可追溯。
2. **仪表视野锁定**：原来 tick 只在 level 漂移>0.12 时才重设 pitch；地库进出/3D 切换会只改 pitch 不改 level，
   导致"没锁住"直到手动重应用。修复：`nativeViewTick/nativeInstTick` 每次 tick(2.5s) 独立纠偏 pitch，
   日志 `main/inst pitch enforced xN target=…`。
3. **巡航车道条不更新**：`LaneBarOverlay.update()` 原来无条件用高德静态 `co.g/h/i/j` 覆盖回调数组，
   而巡航态 co.* 是导航残留数据 → 仪表车道冻结（左/直/直）。修复：仅导航态用 co 校正，
   巡航态使用 AndroidWidgetCruise 回调的 LaneInfo 数组；并新增 nvalogs 记录
   `[Lane] cb navi=… front=… rec=…`、`[Lane] rebuild navi=… n=… panel=…`。
4. 验证（模拟器）：日志出现日期、`main/inst pitch enforced x1 target=89.0`；巡航车道逻辑按代码路径修正，
   需真车巡航换路复测（新日志可直接看到内容回调）。

## v307：车道指引巡航/导航复查修复；车道级导航调研 — 2026-12-07

### 车道指引复查（已修）
- **主屏隐藏期间不再丢弃内容**：`update()` 原在 `hard==0` 时 `hideView(); return;`，而高德常先回调内容后回调可见性，
  内容被丢弃 → 之后 showBar 显示旧图（巡航换路不更新）。v307 改为始终缓存最新内容，只控制显示；
  `showBar()` 若有缓存内容而自绘位图未生成，先 rebuildSprites 再显示。
- **导航/巡航判定**：`LaneBridge.isInNavi()` 改用 native `OnStartNavi/OnEndStopNavi` 维护的
  `EtaBootstrap.navActive`（精确），反射兜底；避免导航刚结束时误用导航态 co.* 残留。
- 新增 nvalogs 记录 `[Lane] cb navi=… front=… rec=…`、`[Lane] rebuild …`、`showBar rebuild from cache …`。
- 真车复测：导航路口、导航结束进巡航连续换路、巡航显隐切换三种场景。

### 车道级导航调研（结论：本地无法打开）
- 车机版内含车道级引擎（libAutoDice 的 lanenavi/LNDS/LaneRender、lane_navi_config.bin、
  bl::LNDSDataOnline 等），但**无 Java/UI 入口**（dex 无 Lnds/LaneLevel 引用、资源无"车道级"文案），
  且开关由云端下发（CloudSwitchForLane* / LANE_SUPPORT_FULL_SCENARIO_LANE_NAVIGATION），
  车道级数据（LNDS tile/高精）需服务端授权下载；设备上无 GLndsConfig.xml/lnds 数据。
- 建议：短期不做；想看车道级用 DiPlay 手机投屏；若投入先 0.5–1 天云控开关探测确认服务端是否封锁。

## 车道级云控开关 逆向 hook 探测（第一步）— 2026-12-07

- 静态：写了 ARM64 ADRP+ADD/LDR xref 查找器，定位 libAutoDice.so 内 17 个车道级引擎关键函数
  （ILaneNavi/ILaneCruise/ILaneRender 创建、LNDS 云下载开关、车道配置解析、
  全场景能力、车道渲染场景 open/close、LaneDataLoaderCloud 等）。
- 运行时：实验探针包 v309probe3 在库加载后尽早装 17 个热补丁（通用 8 寄存器透明转发），
  其中 6 个强制 true（LNDS 下载/统计、ILaneRender::create），其余只记录调用；
  日志 `DshLL` / nvalogs `[LaneLevel]`。
- 模拟器：hooks 安装成功；日志采集受 houdini/多进程/车机协议影响不稳定，结论待真车测试：
  装 probe → 导航 5–10 分钟 → 抓 `adb logcat -d -s DshLL`；判定规则见
  《车道级云控开关逆向hook-探测报告-2026-12-07.md》。
- 正式源码已移除探针（归档 `_work/experiments/ds_lanelevel_probe_v309.c`）；
  `LANE_HOOK_MAX` 40→96（避免实验钩子占满槽位）。正式版仍为 v307。

## v310：自绘「全程路况条」+ 调参 v50 — 2026-12-07

- 数据：`AndroidProtocolExe.sendTmcSegment` smali 钩子 → `TmcBridge`（TmcSegmentData 分段路况解析，
  status/percent/distance + total/finish），构建脚本自动打钩（tools/patch_tmc_hook.py）。
- 自绘：`RouteTrafficBarView` 对齐主屏样式（白色圆角描边 + 分段路况色 + 顶部蓝色终点圆点 +
  底部白色圆形车标内蓝色箭头），车标按 finish/total 随行程移动；W/H 改变时全部几何动态重算。
- Overlay：`RouteTrafficBarOverlay` 挂 display 1；默认 X=48、Y=79、W=24、H=452（主屏条实测宽高，
  仪表左侧垂直居中）；导航结束/6s 无数据/一键隐藏自动隐藏。
- 配置：EtaConfig.tmcShow/tmcX/tmcY/tmcW/tmcH/tmcMarkBg/tmcMarkFg（默认白底 0xFF2B70FF 蓝箭头）。
- 调参 v50：新增「全程路况」页（X/Y/W/H、车标背景/前景 RGB+预览、显示开关、应用/读取/恢复默认）。
- 模拟器验证：TMC 数据正常；finish 0→255 车标上移约 14px（与比例计算一致）；改 60×300 + 黑底黄箭头
  即时重绘；显示开关隐藏/恢复有效。

## v311 + 调参 v52：全程路况条样式修正 — 2026-12-07

- 车标：白色填充圆（直径≈条宽，细描边）+ 蓝色三角镖（尖朝上）；顶部不再画圆点，顶部就是一段路况。
- 颜色映射：0=蓝（无路况数据段）、10=灰（起点/已行驶）、1绿 2黄 3红 4深红。
- 配置自愈：W/H 异常小值回落 24/452、颜色 alpha=0 回落默认；apply 广播只覆盖明确带 tmc 字段的项。
- 调参 v52：修复 refreshSliders 提前 return 导致的全套问题（滑杆不刷新/两色联动/应用 4×40 隐形/恢复默认无效/提示被覆盖），
  并把 TMC 分支放到 refreshSliders/syncLabels 最前；滑杆松手自动应用；应用/读取/恢复默认分别给出提示。

