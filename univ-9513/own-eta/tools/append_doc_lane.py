import io

p = r'C:\Deepseek\Nav9.5.0013\视野调节-技术结论与交付-2026-12-02.md'
add = '''

---

## 追加（2026-12-02）：副屏车道条可调位置/缩放/透明度/背景色

### 结论
- 副屏原生车道条（GFrame `CGCustomCruiseTrafficLaneView`）位置/样式不可调；
- 主屏顶部车道指引是 Java View：混淆类 `hh`（`nk` → `ge` → LinearLayout），
  构造 `(Context,int,int)`，方法 `t(int[] back,int[] front,int[] ext,boolean[] rec,int,int,boolean navi)`；
- 已在副屏 overlay 中实例化同一个 `hh`，因此外观与主屏完全一致。

### 数据与实现
- smali 挂钩：`AndroidWidgetNavi.onShowNaviLaneInfo`、`AndroidWidgetCruise.onShowCruiseLaneInfo`、
  `se.setLaneInfo`、`nm.n`、`ob.l` → `LaneBridge` → `LaneBarOverlay`；
- 位置/缩放/透明度：`setX/setY`、`setScaleX/Y`、`setAlpha`；
- 背景：`hh.getDriveWayContainer()` 内层容器；`laneBg=0` 保留原生蓝底，非 0 换纯色圆角；
- 原生副屏车道条已用 `UiConfigs.IsLaneVisiable=0` 关闭，避免重复；
- 高德 `onHideNaviLaneInfo` 是周期性回调，已忽略（否则车道条 1~2 秒就消失）；
  仅 空数据 / 退出导航 / 30 秒无数据 时隐藏。

### 调参入口
调参 App 左侧新增「车道条」：X 偏移、Y 偏移、缩放、透明度、自定义背景色（不勾选=原生蓝底）、显示开关；
立即生效并持久化（`laneX/laneY/laneScale/laneAlpha/laneBg/laneShow`）。

### 实测
- 导航中副屏显示同款蓝底车道条（左转白/直行浅蓝/右转浅蓝）；
- 改为 X=1100、Y=300、140%、透明度 150、自定义底色后立即移动/放大/变透明/换底色；
- 连续 16 秒以上保持显示，箭头随导航刷新。

### 交付物更新
- `飞屏-ETA自绘-v176.apk`（新增车道条控制、原生车道条关闭）
- `高德仪表调参-v27.apk`（新增「车道条」面板）
'''
s = io.open(p, encoding='utf-8').read()
io.open(p, 'w', encoding='utf-8', newline='\n').write(s + add)
print('appended', len(add))
