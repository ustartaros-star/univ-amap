import io
import os

own = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
p = os.path.join(own, 'src', 'com', 'dsheta', 'EtaBootstrap.java')
s = io.open(p, encoding='utf-8').read()

# 1) 新增显式 System.load 方法（不走 NativeBridge 类初始化）
if 'loadNativeForReal' not in s:
    helper = '''
    private static volatile boolean nativeForcedLoaded = false;

    /** 广播路径上显式加载 libdsheta.so：加载即执行 C 构造函数（装视野钩子）。 */
    static void loadNativeForReal() {
        if (nativeForcedLoaded) {
            return;
        }
        try {
            String dir = GuideBridge.appCtx.getApplicationInfo().nativeLibraryDir;
            String path = dir + "/libdsheta.so";
            System.load(path);
            nativeForcedLoaded = true;
            Log.w(TAG, "System.load ok: " + path);
        } catch (Throwable t) {
            Log.w(TAG, "System.load failed", t);
        }
    }

'''
    idx = s.find('    /** 发 10116 小屏/全屏切换')
    assert idx > 0
    s = s[:idx] + helper + s[idx:]
    print('loadNativeForReal added')

# 2) 接收器 onReceive 最开头调用
marker = 'public void onReceive(android.content.Context context, android.content.Intent intent) {'
if marker in s and 'loadNativeForReal();\n' not in s.split(marker)[1][:200]:
    i = s.find(marker)
    j = i + len(marker)
    s = s[:j] + '\n            loadNativeForReal();' + s[j:]
    print('receiver head load ok')

# 3) apply 分支：写文件后加载
old = '''                writeScaleFile(EtaConfig.mapScale);
                try {
                    NativeBridge.ensureLoaded();
                } catch (Throwable ignore) {
                }
                postScreenRefresh(context);'''
new = '''                writeScaleFile(EtaConfig.mapScale);
                loadNativeForReal();
                postScreenRefresh(context);'''
if old in s:
    s = s.replace(old, new, 1)
    print('apply load ok')

io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
