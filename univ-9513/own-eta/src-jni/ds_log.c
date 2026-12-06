/* ds_log.c — 回环日志（异步写文件，最多 5 个文件 × 5MB）
 *
 * 目录优先级：/data/local/tmp/nvalogs → /sdcard/nvalogs → 应用 files/nvalogs
 * 文件：nva_1.log（当前）… nva_5.log（最旧）；单个超过 5MB 自动轮转。
 * 写入走内存环形缓冲 + 后台线程，调用方不阻塞（不参与主线程）。
 */
#include <stdint.h>
#include <stdarg.h>
#include <fcntl.h>
#include <time.h>
#include <pthread.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <sys/stat.h>
#include <sys/types.h>

#define DSHLOG_MAX_FILES      5
#define DSHLOG_MAX_FILE_BYTES (5 * 1024 * 1024)
#define DSHLOG_BUF_SIZE       (256 * 1024)
#define DSHLOG_LINE_MAX       1024

void dshLogWrite(const char *tag, const char *fmt, ...);
void dshLogWriteStr(const char *tag, const char *msg);
const char *dshLogPath(void);
void dshLogFlush(void);

static char g_dshLogDir[256];
static char g_dshLogCur[300];
static int g_dshLogFd = -1;
static long g_dshLogSize = 0;
static volatile int g_dshLogInited = 0;
static volatile int g_dshLogThreadStarted = 0;
static volatile int g_dshLogStop = 0;

static pthread_mutex_t g_dshLogMutex = PTHREAD_MUTEX_INITIALIZER;
static char g_dshRing[DSHLOG_BUF_SIZE];
static size_t g_dshRingHead = 0;
static size_t g_dshRingTail = 0;
static size_t g_dshRingLen = 0;

static const char *dshLogCandidates[] = {
        "/data/local/tmp/nvalogs",
        "/sdcard/nvalogs",
        "/storage/emulated/0/nvalogs"
};

static int dshLogMkdirs(const char *path) {
    char tmp[256];
    size_t n = strlen(path);
    if (n == 0 || n >= sizeof(tmp)) {
        return 0;
    }
    memcpy(tmp, path, n + 1);
    for (size_t i = 1; i < n; i++) {
        if (tmp[i] == '/') {
            tmp[i] = 0;
            mkdir(tmp, 0777);
            tmp[i] = '/';
        }
    }
    if (mkdir(tmp, 0777) != 0) {
        struct stat st;
        if (stat(tmp, &st) != 0 || !S_ISDIR(st.st_mode)) {
            return 0;
        }
    }
    return 1;
}

static void dshLogBuildPath(const char *name, char *out, size_t outLen) {
    snprintf(out, outLen, "%s/%s", g_dshLogDir, name);
}

static int dshLogRotate(void) {
    if (g_dshLogFd >= 0) {
        close(g_dshLogFd);
        g_dshLogFd = -1;
    }
    char a[320], b[320];
    /* 删最旧 nva_5 */
    dshLogBuildPath("nva_5.log", a, sizeof(a));
    unlink(a);
    /* nva_4->5, nva_3->4, nva_2->3, nva_1->2 */
    for (int i = DSHLOG_MAX_FILES - 1; i >= 1; i--) {
        char src[32], dst[32];
        snprintf(src, sizeof(src), "nva_%d.log", i);
        snprintf(dst, sizeof(dst), "nva_%d.log", i + 1);
        dshLogBuildPath(src, a, sizeof(a));
        dshLogBuildPath(dst, b, sizeof(b));
        rename(a, b);
    }
    dshLogBuildPath("nva_1.log", g_dshLogCur, sizeof(g_dshLogCur));
    g_dshLogFd = open(g_dshLogCur, O_WRONLY | O_CREAT | O_TRUNC, 0666);
    g_dshLogSize = 0;
    return g_dshLogFd >= 0;
}

static int dshLogOpenCurrent(void) {
    dshLogBuildPath("nva_1.log", g_dshLogCur, sizeof(g_dshLogCur));
    g_dshLogFd = open(g_dshLogCur, O_WRONLY | O_CREAT | O_APPEND, 0666);
    if (g_dshLogFd < 0) {
        return 0;
    }
    struct stat st;
    if (stat(g_dshLogCur, &st) == 0) {
        g_dshLogSize = (long) st.st_size;
    } else {
        g_dshLogSize = 0;
    }
    return 1;
}

static void dshLogDrainToFile(void) {
    char tmp[8192];
    while (1) {
        pthread_mutex_lock(&g_dshLogMutex);
        size_t n = g_dshRingLen;
        if (n == 0) {
            pthread_mutex_unlock(&g_dshLogMutex);
            return;
        }
        if (n > sizeof(tmp)) {
            n = sizeof(tmp);
        }
        for (size_t i = 0; i < n; i++) {
            tmp[i] = g_dshRing[g_dshRingTail];
            g_dshRingTail = (g_dshRingTail + 1) % DSHLOG_BUF_SIZE;
        }
        g_dshRingLen -= n;
        pthread_mutex_unlock(&g_dshLogMutex);

        if (g_dshLogFd < 0) {
            dshLogOpenCurrent();
        }
        if (g_dshLogFd >= 0) {
            ssize_t w = write(g_dshLogFd, tmp, n);
            if (w > 0) {
                g_dshLogSize += w;
            }
            if (g_dshLogSize >= DSHLOG_MAX_FILE_BYTES) {
                dshLogRotate();
            }
        }
    }
}

static void *dshLogThreadMain(void *arg) {
    (void) arg;
    while (!g_dshLogStop) {
        usleep(150 * 1000);
        dshLogDrainToFile();
        if (g_dshLogFd >= 0) {
            fsync(g_dshLogFd);
        }
    }
    dshLogDrainToFile();
    return 0;
}

static void dshLogStartThread(void) {
    if (g_dshLogThreadStarted) {
        return;
    }
    g_dshLogThreadStarted = 1;
    pthread_t th;
    if (pthread_create(&th, 0, dshLogThreadMain, 0) == 0) {
        pthread_detach(th);
    }
}

static int dshLogInitOnce(void) {
    if (g_dshLogInited) {
        return g_dshLogFd >= 0;
    }
    g_dshLogInited = 1;
    int ok = 0;
    for (size_t i = 0; i < sizeof(dshLogCandidates) / sizeof(dshLogCandidates[0]); i++) {
        const char *dir = dshLogCandidates[i];
        if (!dshLogMkdirs(dir)) {
            continue;
        }
        snprintf(g_dshLogDir, sizeof(g_dshLogDir), "%s", dir);
        if (dshLogOpenCurrent()) {
            ok = 1;
            break;
        }
    }
    if (!ok) {
        /* 最后的兜底：应用私有目录 */
        const char *dir = "/data/data/com.autonavi.amapauto/files/nvalogs";
        if (dshLogMkdirs(dir)) {
            snprintf(g_dshLogDir, sizeof(g_dshLogDir), "%s", dir);
            ok = dshLogOpenCurrent();
        }
    }
    dshLogStartThread();
    if (ok) {
        dshLogWrite("DSHLOG", "==== log start dir=%s ====", g_dshLogDir);
    }
    return ok;
}

/* ---- 高频重复日志抑制（v272）：相同 tag+内容 800ms 内只记一次；全局上限 300 行/秒 ---- */
#define DSHLOG_TAG_SLOTS 32
#define DSHLOG_DUP_WINDOW_MS 800
static struct {
    uint32_t hash;
    long long lastMs;
} g_dshDup[DSHLOG_TAG_SLOTS];
static volatile long long g_dshDropped = 0;

static long long dshNowMs(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (long long) t.tv_sec * 1000 + t.tv_nsec / 1000000;
}

static uint32_t dshHash2(const char *a, const char *b) {
    uint32_t h = 2166136261u;
    for (; a && *a; a++) {
        h ^= (uint8_t) *a;
        h *= 16777619u;
    }
    h ^= (uint8_t) '|';
    h *= 16777619u;
    for (; b && *b; b++) {
        h ^= (uint8_t) *b;
        h *= 16777619u;
    }
    return h;
}

static int dshShouldEmit(const char *tag, const char *msg) {
    long long now = dshNowMs();
    uint32_t h = dshHash2(tag ? tag : "-", msg ? msg : "");
    int slot = (int) (h % DSHLOG_TAG_SLOTS);
    if (g_dshDup[slot].hash == h && (now - g_dshDup[slot].lastMs) < DSHLOG_DUP_WINDOW_MS) {
        g_dshDropped++;
        return 0;
    }
    g_dshDup[slot].hash = h;
    g_dshDup[slot].lastMs = now;
    return 1;
}

static int dshRateAllow(void) {
    static long long secStart = 0;
    static int secCount = 0;
    long long now = dshNowMs();
    if (now - secStart >= 1000) {
        secStart = now;
        secCount = 0;
    }
    if (++secCount > 300) {
        g_dshDropped++;
        return 0;
    }
    return 1;
}

void dshLogWrite(const char *tag, const char *fmt, ...) {
    if (!dshLogInitOnce()) {
        return;
    }
    char msg[DSHLOG_LINE_MAX];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(msg, sizeof(msg), fmt, ap);
    va_end(ap);
    if (!dshShouldEmit(tag, msg) || !dshRateAllow()) {
        return;
    }
    char line[DSHLOG_LINE_MAX];
    struct timespec ts;
    clock_gettime(CLOCK_REALTIME, &ts);
    struct tm tmv;
    localtime_r(&ts.tv_sec, &tmv);
    /* v306：日志行带日期，便于跨天排查 */
    int off = snprintf(line, sizeof(line), "%04d-%02d-%02d %02d:%02d:%02d.%03d [%s] ",
                       tmv.tm_year + 1900, tmv.tm_mon + 1, tmv.tm_mday,
                       tmv.tm_hour, tmv.tm_min, tmv.tm_sec,
                       (int) (ts.tv_nsec / 1000000), tag ? tag : "-");
    if (off < 0 || off >= (int) sizeof(line)) {
        return;
    }
    snprintf(line + off, sizeof(line) - off - 2, "%s", msg);
    size_t len = strlen(line);
    if (len > sizeof(line) - 2) {
        len = sizeof(line) - 2;
    }
    line[len++] = '\n';
    pthread_mutex_lock(&g_dshLogMutex);
    if (len >= DSHLOG_BUF_SIZE) {
        len = DSHLOG_BUF_SIZE - 1;
    }
    if (g_dshRingLen + len > DSHLOG_BUF_SIZE) {
        size_t drop = g_dshRingLen + len - DSHLOG_BUF_SIZE;
        g_dshRingTail = (g_dshRingTail + drop) % DSHLOG_BUF_SIZE;
        g_dshRingLen -= drop;
    }
    for (size_t i = 0; i < len; i++) {
        g_dshRing[g_dshRingHead] = line[i];
        g_dshRingHead = (g_dshRingHead + 1) % DSHLOG_BUF_SIZE;
    }
    g_dshRingLen += len;
    pthread_mutex_unlock(&g_dshLogMutex);
}
void dshLogWriteStr(const char *tag, const char *msg) {
    dshLogWrite(tag, "%s", msg ? msg : "");
}

const char *dshLogPath(void) {
    dshLogInitOnce();
    return g_dshLogDir;
}

void dshLogFlush(void) {
    if (!dshLogInitOnce()) {
        return;
    }
    dshLogDrainToFile();
    if (g_dshLogFd >= 0) {
        fsync(g_dshLogFd);
    }
}

/* ---------- JNI ---------- */
JNIEXPORT void JNICALL
Java_com_dsheta_DshLog_nativeLog(JNIEnv *env, jclass clazz, jstring tag, jstring msg) {
    (void) clazz;
    const char *t = 0;
    const char *m = 0;
    if (tag != 0) {
        t = (*env)->GetStringUTFChars(env, tag, 0);
    }
    if (msg != 0) {
        m = (*env)->GetStringUTFChars(env, msg, 0);
    }
    dshLogWriteStr(t ? t : "Java", m ? m : "");
    if (t != 0) {
        (*env)->ReleaseStringUTFChars(env, tag, t);
    }
    if (m != 0) {
        (*env)->ReleaseStringUTFChars(env, msg, m);
    }
}

JNIEXPORT jstring JNICALL
Java_com_dsheta_DshLog_nativeLogPath(JNIEnv *env, jclass clazz) {
    (void) clazz;
    return (*env)->NewStringUTF(env, dshLogPath());
}

JNIEXPORT void JNICALL
Java_com_dsheta_DshLog_nativeLogFlush(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    dshLogFlush();
}

/* 原生模块统一日志入口（同时发 logcat 与文件） */
void dshLogNative(const char *tag, const char *fmt, ...) {
    char buf[768];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    __android_log_print(ANDROID_LOG_WARN, tag ? tag : "Dsh", "%s", buf);
    dshLogWrite(tag, "%s", buf);
}
