import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\src\com\dsheta\SpeedLimitView.java'
s = io.open(p, encoding='utf-8').read()
repl = [
    ("ring.setStrokeWidth(dp(5f * scale));", "ring.setStrokeWidth(dp(6f * scale));"),
    ("return dp(8f * scale);", "return dp(6f * scale);"),
    ("return dp(14f * scale);", "return dp(16f * scale);"),
    ("return dp(6f * scale);\n    }\n\n    private float circleSize", "return dp(1f * scale);\n    }\n\n    private float circleSize"),
    ("float base = dp(53f * scale);", "float base = dp(66f * scale);"),
    ("pSpeed.setTextSize(dp(30f * scale));", "pSpeed.setTextSize(dp(38f * scale));"),
    ("float need = tw + dp(18f * scale);", "float need = tw + dp(22f * scale);"),
    ("return (speed > 0 && road.length() > 0) ? dp(12f * scale) : 0f;",
     "return (speed > 0 && road.length() > 0) ? dp(16f * scale) : 0f;"),
    ("return dp(30f * scale);", "return dp(38f * scale);"),
    ("float base = dp(30f * scale);", "float base = dp(38f * scale);"),
]
for a, b in repl:
    if a not in s:
        print('MISS:', a[:60].replace('\n', '\\n'))
    s = s.replace(a, b)
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('done')
