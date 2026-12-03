package com.dsheta;

import android.util.Log;

/**
 * 回环日志：/data/local/tmp/nvalogs（不可写时回退 /sdcard/nvalogs 或应用私有目录）。
 * 最多保留 5 个文件、每个最大 5MB；native 侧异步写入（环形缓冲 + 后台线程），不阻塞主线程。
 *
 * 用法：DshLog.w("Tag", "message")；日志同时进 logcat。
 */
public final class DshLog {

    private static final String TAG = "DshLog";
    private static volatile boolean loaded = false;
    private static volatile boolean installed = false;

    private DshLog() {
    }

    private static synchronized boolean ensure() {
        if (loaded) {
            return true;
        }
        try {
            System.loadLibrary("dsheta");
            loaded = true;
        } catch (Throwable t) {
            Log.w(TAG, "DshLog native load failed: " + t);
        }
        return loaded;
    }

    public static void w(String tag, String msg) {
        if (ensure()) {
            try {
                nativeLog(tag, msg);
                return;
            } catch (Throwable ignore) {
            }
        }
        Log.w(tag, msg);
    }

    public static String path() {
        if (!ensure()) {
            return "?";
        }
        try {
            return nativeLogPath();
        } catch (Throwable t) {
            return "?";
        }
    }

    public static void flush() {
        if (!ensure()) {
            return;
        }
        try {
            nativeLogFlush();
        } catch (Throwable ignore) {
        }
    }

    /* ===== 音频焦点诊断（v267，音乐共存问题排查） ===== */
    public static void audioFocus(int hint) {
        w("AudioFocus", "requestFocusSystem hint=" + hint);
    }

    public static void audioFocusReq(int durationHint, int audioType) {
        w("AudioFocus", "requestFocus durationHint=" + durationHint + " audioType=" + audioType);
    }

    public static void audioFocusCfg(int durationHint, int audioType, int audioMode,
                                     int needFocus, int playWithoutFocus) {
        w("AudioFocus", "cfg durationHint=" + durationHint + " audioType=" + audioType
                + " audioMode=" + audioMode + " needFocus=" + needFocus
                + " playWithoutFocus=" + playWithoutFocus);
    }

    public static void audioFocusAbandon() {
        w("AudioFocus", "abandonAudioFocus");
    }
    /** 安装全局未捕获异常记录（写文件后交给原处理器）。 */
    public static void installCrashHandler() {
        if (installed) {
            return;
        }
        installed = true;
        try {
            final Thread.UncaughtExceptionHandler def = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(Thread t, Throwable e) {
                    try {
                        java.io.StringWriter sw = new java.io.StringWriter();
                        e.printStackTrace(new java.io.PrintWriter(sw));
                        w("FATAL", "thread=" + (t != null ? t.getName() : "?")
                                + "\n" + sw.toString());
                        flush();
                    } catch (Throwable ignore) {
                    }
                    if (def != null) {
                        def.uncaughtException(t, e);
                    }
                }
            });
            w("DshLog", "crash handler installed");
        } catch (Throwable ignore) {
        }
    }

    private static native void nativeLog(String tag, String msg);

    private static native String nativeLogPath();

    private static native void nativeLogFlush();
}
