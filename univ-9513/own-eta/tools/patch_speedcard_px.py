import io

p = r'C:\Deepseek\Nav9.5.0013\univ-9513\own-eta\src\com\dsheta\SpeedLimitView.java'
s = io.open(p, encoding='utf-8').read()

repl = [
    ("    private static final float BASE = 0.757f;",
     "    /** 固定像素基准（1920x720）：不随屏幕 dpi 变化，只乘调参缩放。 */"),
    ("""    float dp(float v) {
        return v * getResources().getDisplayMetrics().density * BASE;
    }""",
     """    float dp(float v) {
        return v;
    }"""),
    ("ring.setStrokeWidth(dp(4.6f * scale));", "ring.setStrokeWidth(dp(5f * scale));"),
    ("return dp(6f * scale);", "return dp(8f * scale);"),
    ("return dp(11f * scale);", "return dp(14f * scale);"),
    ("return dp(3f * scale);", "return dp(6f * scale);"),
    ("float base = dp(26f * scale);", "float base = dp(53f * scale);"),
    ("pSpeed.setTextSize(dp(16f * scale));", "pSpeed.setTextSize(dp(30f * scale));"),
    ("float need = tw + dp(13f * scale);", "float need = tw + dp(18f * scale);"),
    ("return (speed > 0 && road.length() > 0) ? dp(8f * scale) : 0f;",
     "return (speed > 0 && road.length() > 0) ? dp(12f * scale) : 0f;"),
    ("return dp(680f * scale);", "return dp(700f * scale);"),
    ("return dp(15f * scale);", "return dp(30f * scale);"),
    ("float base = dp(15f * scale);", "float base = dp(30f * scale);"),
    ("float maxW = d * 0.80f;", "float maxW = d * 0.72f;"),
    ("(int) dp(120f * scale)", "(int) dp(140f * scale)"),
]
for a, b in repl:
    if a not in s:
        print('MISS:', a[:50])
    s = s.replace(a, b)
io.open(p, 'w', encoding='utf-8', newline='').write(s)
print('done')
