/* ds_crash_dump.c — v299 诊断：native 致命信号转储 + 操作面包屑
 *
 * 目的：车机上高德偶发 native/整体崩溃时，我们的 nvalogs 只有日志没有堆栈；
 * 这里装 SIGSEGV/SIGBUS/SIGILL/SIGFPE/SIGABRT 处理器，崩溃瞬间把
 *   信号 / fault 地址 / 线程名 / pc-lr-sp 及其所在库与偏移 / 最近 96 条面包屑
 * 追加写入 /sdcard/nvalogs/crash_native.log，然后恢复默认处理重新触发，
 * 系统 tombstone / 车机崩溃处理不受影响（延迟几毫秒）。
 *
 * 面包屑由 native 钩子 + Java 关键点（NativeBridge.crumb）写入环形缓冲，崩溃后可还原"最后在做什么"。
 */
#include <signal.h>
#include <ucontext.h>
#include <fcntl.h>
#include <unistd.h>
#include <string.h>
#include <stdint.h>
#include <stdio.h>
#include <time.h>
#include <errno.h>
#include <sys/syscall.h>
#include <sys/stat.h>
#include <android/log.h>
#include <pthread.h>

#define DS_CRUMB_MAX 96
#define DS_CRUMB_TAG 34

typedef struct {
    long long ms;
    char tag[DS_CRUMB_TAG];
    int v;
} DsCrumb;

static DsCrumb g_dsCrumbs[DS_CRUMB_MAX];
static volatile int g_dsCrumbIdx = 0;
static volatile sig_atomic_t g_dsInCrash = 0;
static char g_dsSigStack[64 * 1024];

/* v305：保存被我们替换掉的上一个信号处理器（一般是高德 DumpCrash），转储后链式调用 */
#define DS_MAX_SIG 32
static struct sigaction g_dsPrevActions[DS_MAX_SIG];
static volatile int g_dsPrevValid[DS_MAX_SIG];
static void dsSignalHandler(int sig, siginfo_t *info, void *uctx);

static long long dsNowMs(void) {
    struct timespec t;
    if (clock_gettime(CLOCK_MONOTONIC, &t) != 0) {
        return 0;
    }
    return (long long) t.tv_sec * 1000 + t.tv_nsec / 1000000;
}

/** 记录一条面包屑（异步信号无关；只在普通线程调用）。 */
void dshCrumb(const char *tag, int v) {
    if (tag == 0) {
        return;
    }
    int i = __sync_fetch_and_add(&g_dsCrumbIdx, 1) % DS_CRUMB_MAX;
    DsCrumb *c = &g_dsCrumbs[i];
    c->ms = dsNowMs();
    c->v = v;
    int n = 0;
    while (tag[n] != 0 && n < DS_CRUMB_TAG - 1) {
        c->tag[n] = tag[n];
        n++;
    }
    c->tag[n] = 0;
}

/* ---------------- 信号安全的小工具 ---------------- */
static int dsAppendStr(char *buf, int pos, int cap, const char *s) {
    if (s == 0) {
        return pos;
    }
    while (*s != 0 && pos < cap - 1) {
        buf[pos++] = *s++;
    }
    buf[pos] = 0;
    return pos;
}

static int dsAppendDec(char *buf, int pos, int cap, long long v) {
    char tmp[24];
    int n = 0;
    int neg = v < 0;
    unsigned long long u = neg ? (unsigned long long) (-v) : (unsigned long long) v;
    do {
        tmp[n++] = (char) ('0' + (u % 10));
        u /= 10;
    } while (u != 0 && n < 22);
    if (pos < cap - 1 && neg) {
        buf[pos++] = '-';
    }
    while (n > 0 && pos < cap - 1) {
        buf[pos++] = tmp[--n];
    }
    buf[pos] = 0;
    return pos;
}

static int dsAppendHex(char *buf, int pos, int cap, unsigned long long v) {
    static const char *hex = "0123456789abcdef";
    char tmp[20];
    int n = 0;
    do {
        tmp[n++] = hex[v & 0xF];
        v >>= 4;
    } while (v != 0 && n < 18);
    if (pos < cap - 2) {
        buf[pos++] = '0';
        buf[pos++] = 'x';
    }
    while (n > 0 && pos < cap - 1) {
        buf[pos++] = tmp[--n];
    }
    buf[pos] = 0;
    return pos;
}

static void dsWriteAll(int fd, const char *p, int n) {
    while (n > 0) {
        ssize_t w = write(fd, p, (size_t) n);
        if (w <= 0) {
            return;
        }
        p += w;
        n -= (int) w;
    }
}

static int dsHexVal(char c) {
    if (c >= '0' && c <= '9') return c - '0';
    if (c >= 'a' && c <= 'f') return c - 'a' + 10;
    if (c >= 'A' && c <= 'F') return c - 'A' + 10;
    return -1;
}

static int dsParseHex(const char *p, uintptr_t *out) {
    uintptr_t v = 0;
    int n = 0;
    while (p[0] != 0) {
        int d = dsHexVal(p[0]);
        if (d < 0) break;
        v = (v << 4) | (uintptr_t) d;
        n++;
        p++;
    }
    *out = v;
    return n;
}

/** 在 /proc/self/maps 里找 addr 所在模块：输出模块路径 + 文件内偏移（流式解析，不截断）。 */
static int dsMapFind(uintptr_t addr, char *mod, int cap, uintptr_t *fileOff) {
    int fd = open("/proc/self/maps", O_RDONLY);
    if (fd < 0) {
        dsAppendStr(mod, 0, cap, "?");
        *fileOff = 0;
        return 0;
    }
    static char chunk[4096];
    static char line[1024];
    int lineLen = 0;
    int found = 0;
    for (;;) {
        ssize_t r = read(fd, chunk, sizeof(chunk));
        if (r <= 0) {
            break;
        }
        for (ssize_t i = 0; i < r; i++) {
            char ch = chunk[i];
            if (ch == '\n') {
                line[lineLen] = 0;
                if (!found && lineLen > 0) {
                    /* start-end perms offset dev inode [path] */
                    uintptr_t start = 0;
                    uintptr_t end = 0;
                    char *sp1 = 0;
                    for (int k = 0; k < lineLen; k++) {
                        if (line[k] == '-') {
                            sp1 = line + k;
                            break;
                        }
                    }
                    if (sp1 != 0) {
                        *sp1 = 0;
                        if (dsParseHex(line, &start) > 0 && dsParseHex(sp1 + 1, &end) > 0
                            && addr >= start && addr < end) {
                            char *q = sp1 + 1;
                            int field = 0;
                            uintptr_t off = 0;
                            char *path = 0;
                            while (*q != 0) {
                                while (*q == ' ') q++;
                                if (*q == 0) break;
                                char *fstart = q;
                                while (*q != 0 && *q != ' ') q++;
                                char save = *q;
                                *q = 0;
                                if (field == 1) {
                                    dsParseHex(fstart, &off);
                                } else if (field >= 4) {
                                    path = fstart;
                                }
                                *q = save;
                                if (path != 0) break;
                                field++;
                            }
                            if (path == 0) {
                                dsAppendStr(mod, 0, cap, "[anon]");
                            } else {
                                dsAppendStr(mod, 0, cap, path);
                            }
                            *fileOff = addr - start + off;
                            found = 1;
                        }
                    }
                }
                lineLen = 0;
            } else if (lineLen < (int) sizeof(line) - 1) {
                line[lineLen++] = ch;
            }
        }
    }
    close(fd);
    if (!found) {
        dsAppendStr(mod, 0, cap, "?");
        *fileOff = 0;
    }
    return found;
}

static void dsThreadName(char *out, int cap) {
    int fd = open("/proc/thread-self/comm", O_RDONLY);
    if (fd < 0) {
        fd = open("/proc/self/comm", O_RDONLY);
    }
    int n = 0;
    if (fd >= 0) {
        n = (int) read(fd, out, (size_t) (cap - 1));
        close(fd);
    }
    if (n < 0) n = 0;
    out[n] = 0;
    for (int i = 0; i < n; i++) {
        if (out[i] == '\n' || out[i] == '\r') {
            out[i] = 0;
            break;
        }
    }
    if (out[0] == 0) {
        dsAppendStr(out, 0, cap, "?");
    }
}

/** 把同一份内容写到所有可写的落盘路径（私有目录 + sdcard 都留一份）。 */
static void dsWriteCrashEverywhere(const char *buf, int len) {
    static const char *paths[] = {
            "/data/user/0/com.autonavi.amapauto/files/crash_native.log",
            "/data/data/com.autonavi.amapauto/files/crash_native.log",
            "/sdcard/nvalogs/crash_native.log",
            "/data/local/tmp/dsh_crash_native.log",
            "/sdcard/crash_native.log"
    };
    for (int i = 0; i < (int) (sizeof(paths) / sizeof(paths[0])); i++) {
        int fd = open(paths[i], O_WRONLY | O_CREAT | O_APPEND, 0666);
        if (fd >= 0) {
            dsWriteAll(fd, buf, len);
            close(fd);
        }
    }
}

static void dsSignalHandler(int sig, siginfo_t *info, void *uctx) {
    if (g_dsInCrash != 0) {
        _exit(97);
    }
    g_dsInCrash = 1;

    char buf[4096];
    int pos = 0;
    char mod[220];
    uintptr_t off = 0;
    char tname[64];

    uintptr_t pc = 0;
    uintptr_t lr = 0;
    uintptr_t sp = 0;
#if defined(__aarch64__)
    ucontext_t *uc = (ucontext_t *) uctx;
    pc = (uintptr_t) uc->uc_mcontext.pc;
    sp = (uintptr_t) uc->uc_mcontext.sp;
    lr = (uintptr_t) uc->uc_mcontext.regs[30];
#endif

    long long now = dsNowMs();
    dsThreadName(tname, sizeof(tname));

    pos = dsAppendStr(buf, pos, sizeof(buf), "\n==== DSH NATIVE CRASH (v299 diag) ====\n");
    pos = dsAppendStr(buf, pos, sizeof(buf), "sig=");
    pos = dsAppendDec(buf, pos, sizeof(buf), sig);
    pos = dsAppendStr(buf, pos, sizeof(buf), " code=");
    pos = dsAppendDec(buf, pos, sizeof(buf), info != 0 ? info->si_code : -1);
    pos = dsAppendStr(buf, pos, sizeof(buf), " fault=");
    pos = dsAppendHex(buf, pos, sizeof(buf), info != 0 ? (unsigned long long) (uintptr_t) info->si_addr : 0);
    pos = dsAppendStr(buf, pos, sizeof(buf), "\ncomm=");
    pos = dsAppendStr(buf, pos, sizeof(buf), tname);
    pos = dsAppendStr(buf, pos, sizeof(buf), " pid=");
    pos = dsAppendDec(buf, pos, sizeof(buf), (long long) getpid());
    pos = dsAppendStr(buf, pos, sizeof(buf), " tid=");
    pos = dsAppendDec(buf, pos, sizeof(buf), (long long) syscall(SYS_gettid));
    pos = dsAppendStr(buf, pos, sizeof(buf), " mono_ms=");
    pos = dsAppendDec(buf, pos, sizeof(buf), now);
    pos = dsAppendStr(buf, pos, sizeof(buf), "\n");

    dsMapFind(pc, mod, sizeof(mod), &off);
    pos = dsAppendStr(buf, pos, sizeof(buf), "pc=");
    pos = dsAppendHex(buf, pos, sizeof(buf), pc);
    pos = dsAppendStr(buf, pos, sizeof(buf), " @ ");
    pos = dsAppendStr(buf, pos, sizeof(buf), mod);
    pos = dsAppendStr(buf, pos, sizeof(buf), "+");
    pos = dsAppendHex(buf, pos, sizeof(buf), off);
    pos = dsAppendStr(buf, pos, sizeof(buf), "\n");

    dsMapFind(lr, mod, sizeof(mod), &off);
    pos = dsAppendStr(buf, pos, sizeof(buf), "lr=");
    pos = dsAppendHex(buf, pos, sizeof(buf), lr);
    pos = dsAppendStr(buf, pos, sizeof(buf), " @ ");
    pos = dsAppendStr(buf, pos, sizeof(buf), mod);
    pos = dsAppendStr(buf, pos, sizeof(buf), "+");
    pos = dsAppendHex(buf, pos, sizeof(buf), off);
    pos = dsAppendStr(buf, pos, sizeof(buf), "\n");

    pos = dsAppendStr(buf, pos, sizeof(buf), "sp=");
    pos = dsAppendHex(buf, pos, sizeof(buf), sp);
    dsMapFind(sp, mod, sizeof(mod), &off);
    pos = dsAppendStr(buf, pos, sizeof(buf), " @ ");
    pos = dsAppendStr(buf, pos, sizeof(buf), mod);
    pos = dsAppendStr(buf, pos, sizeof(buf), "\n");

    pos = dsAppendStr(buf, pos, sizeof(buf), "--- crumbs (oldest->newest) ---\n");
    int startIdx = (g_dsCrumbIdx >= DS_CRUMB_MAX) ? (g_dsCrumbIdx % DS_CRUMB_MAX) : 0;
    int total = g_dsCrumbIdx < DS_CRUMB_MAX ? g_dsCrumbIdx : DS_CRUMB_MAX;
    for (int k = 0; k < total; k++) {
        int idx = (startIdx + k) % DS_CRUMB_MAX;
        DsCrumb *c = &g_dsCrumbs[idx];
        if (c->ms <= 0) {
            continue;
        }
        pos = dsAppendStr(buf, pos, sizeof(buf), "-");
        pos = dsAppendDec(buf, pos, sizeof(buf), now - c->ms);
        pos = dsAppendStr(buf, pos, sizeof(buf), "ms ");
        pos = dsAppendStr(buf, pos, sizeof(buf), c->tag);
        pos = dsAppendStr(buf, pos, sizeof(buf), "=");
        pos = dsAppendDec(buf, pos, sizeof(buf), c->v);
        pos = dsAppendStr(buf, pos, sizeof(buf), "\n");
    }
    pos = dsAppendStr(buf, pos, sizeof(buf), "==== END ====\n");

    dsWriteCrashEverywhere(buf, pos);

    /* 额外打一行 logcat（文件写失败时至少这里能看到） */
    dsMapFind(pc, mod, sizeof(mod), &off);
    __android_log_print(ANDROID_LOG_ERROR, "DshCrash",
                        "NATIVE CRASH sig=%d comm=%s pc=%p %s+0x%x", sig, tname,
                        (void *) pc, mod, (unsigned) off);

    /* v305：链式调用被我们替换掉的上一个处理器（一般是高德 DumpCrash），避免丢失高德报告 */
    if (sig > 0 && sig < DS_MAX_SIG && g_dsPrevValid[sig]) {
        struct sigaction *pa = &g_dsPrevActions[sig];
        void *prevFn = (void *) ((pa->sa_flags & SA_SIGINFO)
                                 ? (void *) pa->sa_sigaction : (void *) pa->sa_handler);
        if (prevFn != 0 && prevFn != (void *) dsSignalHandler
            && pa->sa_handler != SIG_DFL && pa->sa_handler != SIG_IGN) {
            if (pa->sa_flags & SA_SIGINFO) {
                pa->sa_sigaction(sig, info, uctx);
            } else {
                pa->sa_handler(sig);
            }
        }
    }

    /* 恢复默认处理并重发，让系统/车机正常走 tombstone 流程 */
    struct sigaction sa;
    memset(&sa, 0, sizeof(sa));
    sa.sa_handler = SIG_DFL;
    sigemptyset(&sa.sa_mask);
    sigaction(sig, &sa, 0);
    sigset_t unblock;
    sigemptyset(&unblock);
    sigaddset(&unblock, sig);
    sigprocmask(SIG_UNBLOCK, &unblock, 0);
    syscall(SYS_tgkill, getpid(), (pid_t) syscall(SYS_gettid), sig);
    /* 兜底：重发后仍不终止则直接退出，避免线程卡住导致进程假活（诊断版曾出现）。 */
    syscall(SYS_exit_group, 139);
    for (;;) {
        pause();
    }
}

static void dsInstallCrashHandler(void) {
    stack_t ss;
    memset(&ss, 0, sizeof(ss));
    ss.ss_sp = g_dsSigStack;
    ss.ss_size = sizeof(g_dsSigStack);
    ss.ss_flags = 0;
    sigaltstack(&ss, 0);

    struct sigaction sa;
    memset(&sa, 0, sizeof(sa));
    sa.sa_sigaction = dsSignalHandler;
    sa.sa_flags = SA_SIGINFO | SA_ONSTACK;
    sigemptyset(&sa.sa_mask);
    int sigs[5] = {SIGSEGV, SIGBUS, SIGILL, SIGFPE, SIGABRT};
    for (int i = 0; i < 5; i++) {
        int sig = sigs[i];
        struct sigaction old;
        memset(&old, 0, sizeof(old));
        if (sigaction(sig, 0, &old) == 0) {
            void *oldFn = (void *) ((old.sa_flags & SA_SIGINFO)
                                    ? (void *) old.sa_sigaction : (void *) old.sa_handler);
            if (oldFn != (void *) dsSignalHandler && old.sa_handler != SIG_DFL
                && old.sa_handler != SIG_IGN) {
                g_dsPrevActions[sig] = old;
                g_dsPrevValid[sig] = 1;
            }
        }
        sigaction(sig, &sa, 0);
    }
    __android_log_print(ANDROID_LOG_WARN, "DshCrash", "native crash dumper installed (v305)");
}

static void *dsCrashReinstallThread(void *arg) {
    (void) arg;
    /* 6s / 20s / 60s 之后每 60s 重装一次，防止高德崩溃上报器后来安装/卸载 handler 让我们失效 */
    int waits[3] = {6, 14, 40};
    for (int k = 0; k < 3; k++) {
        sleep(waits[k]);
        dsInstallCrashHandler();
    }
    for (;;) {
        sleep(60);
        dsInstallCrashHandler();
    }
    return 0;
}

__attribute__((constructor)) static void dsCrashDumpCtor(void) {
    dsInstallCrashHandler();
    dshCrumb("N.boot", 1);
    pthread_t th;
    if (pthread_create(&th, 0, dsCrashReinstallThread, 0) == 0) {
        pthread_detach(th);
    }
}

/* Java 侧面包屑：NativeBridge.crumb(tag, v) */
JNIEXPORT void JNICALL
Java_com_dsheta_NativeBridge_nativeCrumb(JNIEnv *env, jclass clazz, jstring tag, jint v) {
    (void) clazz;
    if (env == 0 || tag == 0) {
        return;
    }
    const char *s = (*env)->GetStringUTFChars(env, tag, 0);
    if (s == 0) {
        return;
    }
    dshCrumb(s, (int) v);
    (*env)->ReleaseStringUTFChars(env, tag, s);
}
