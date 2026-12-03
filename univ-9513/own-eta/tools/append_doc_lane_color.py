import io

p = r'C:\Deepseek\Nav9.5.0013\视野调节-技术结论与交付-2026-12-02.md'
add = '''

---

## 追加（2026-12-02 第五轮）：副屏车道条配色对齐主屏

### 问题
- 主屏（native HMI）：推荐车道 **白色**，不建议车道 **深蓝**；
- 副屏（我们用的 `hh` Java 视图）：推荐车道 白色，不建议车道却是 **半透明白**（在蓝底上呈浅蓝），
  因为 Java 侧拿到的 `LaneInfo.recommend` 一直是 `null`（已在日志确认 `co.j=null`），
  `hh` 只能按方向给不同透明度。

### 解决
- 不依赖 recommend：`hh` 对每条车道用一个 ImageView 画箭头，推荐/不建议的差别体现在
  位图**不透明度**上（实测推荐档 alpha≈206，不建议档 180 / 102）。
- 每次 `t()` 重建车道后，遍历 `getDriveWayContainer()` 的子 ImageView，按 alpha 分档：
  最亮的一档保持白色（推荐），其余加 `PorterDuff.SRC_IN` 深蓝滤镜 `#1B3E7A`（保留原透明度）。
- 实测分类日志：`max=206 thr=191 0/a102=dark 1/a206=white 2/a206=white 3/a180=dark`，
  副屏车道条变为：左转深蓝、直行白色、右转深蓝 —— 与主屏一致。

### 交付物更新
- `飞屏-ETA自绘-v190.apk`（车道条配色对齐主屏）
- `高德仪表调参-v29.apk`（不变）
'''
s = io.open(p, encoding='utf-8').read()
io.open(p, 'w', encoding='utf-8', newline='\n').write(s + add)
print('appended', len(add))
