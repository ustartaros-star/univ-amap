import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\README.md'
add = '''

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
'''
s = io.open(p, encoding='utf-8').read()
io.open(p, 'w', encoding='utf-8', newline='\n').write(s + add)
print('appended', len(add))
