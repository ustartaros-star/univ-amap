import io

p = r'C:\Deepseek\Nav9.5.0013\视野调节-技术结论与交付-2026-12-02.md'
add = '''

---

## 追加（2026-12-02 第六轮）：车道条逐像素配色 + 跟随隐藏

### 1. 直行右转车道不能整格变灰
- 主屏：同一格“直行+右转”里，直行方向白色、右转分支深蓝；
- 我们之前按整格 alpha 分档，整格都变深蓝。
- 修复：改成**逐像素**处理车道位图 —— alpha≥160 的像素保持白色（推荐方向），
  8<alpha<160 的像素改为深蓝 `#1B3E7A`（不建议方向，稍微提高不透明度），再 `setImageBitmap` 回写。
- 实测（放大）：左转深蓝、两条直行白色、第四条“白色直行 + 深蓝右转分支”，与主屏一致。

### 2. 主屏没有车道指引了，副屏还在
- 原来完全忽略 `onHideNaviLaneInfo`，主屏隐藏后副屏会一直留着旧数据。
- 读原逻辑：`onHideNaviLaneInfo(scene)` 里 **scene=0** 才是真正隐藏
  （会清空车道数据 `ob.k()`、重置 widget、`se.setLaneInfo(null)`）；
  scene=1 只是清 `se` 的 laneInfo（切换/瞬时）。
- 修复：hook 把 scene 传进来，scene=0 时延迟 **2.5 秒**隐藏；
  这期间若有新的车道数据（show/update）则取消 —— 兼容“隐藏后立刻重新显示”的抖动。
- 巡航的 `onHideCruiseLaneInfo` 仍然只记录，不隐藏（避免巡航闪烁）。

### 交付物更新
- `飞屏-ETA自绘-v192.apk`
- `高德仪表调参-v29.apk`（不变）
'''
s = io.open(p, encoding='utf-8').read()
io.open(p, 'w', encoding='utf-8', newline='\n').write(s + add)
print('appended', len(add))
