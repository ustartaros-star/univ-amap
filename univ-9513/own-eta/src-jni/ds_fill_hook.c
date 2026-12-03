/* 钩子：hmi::CFillSAPAItem::FillSAPAItem（libautonavi 偏移 0xb21b54）
 * 只做内存拷贝（环形缓冲），不在渲染线程做任何文件 IO，避免卡顿主屏。
 * 通过命令 dumpfill 导出。被 dstheta.c 包含。 */

#define FILL_OFF 0xb21b54ULL
#define FILL_REC_SIZE (32 + 3 * 512)
#define FILL_REC_COUNT 256

typedef struct FillCtx {
    uintptr_t base;
    int found;
} FillCtx;

static int findLibAutonavi3(struct dl_phdr_info *info, size_t size, void *data) {
    (void) size;
    FillCtx *mi = (FillCtx *) data;
    if (info->dlpi_name == 0 || strstr(info->dlpi_name, "libautonavi.so") == 0) {
        return 0;
    }
    mi->base = (uintptr_t) info->dlpi_addr;
    mi->found = 1;
    return 1;
}

static void *g_fillTramp = 0;
static volatile int g_fillReady = 0;
static volatile int g_fillCount = 0;
static unsigned char g_fillRing[FILL_REC_COUNT][FILL_REC_SIZE];
static volatile int g_fillHead = 0;

static void fillHook(void *thiz, void *a1, void *a2, void *a3) {
    int n = __sync_add_and_fetch(&g_fillCount, 1);
    if (n <= 2000) {
        int slot = g_fillHead;
        unsigned char *rec = g_fillRing[slot];
        memset(rec, 0, FILL_REC_SIZE);
        rec[0] = 'D';
        rec[1] = 'F';
        rec[2] = 'I';
        rec[3] = 'L';
        *(int *) (rec + 4) = n;
        *(uintptr_t *) (rec + 8) = (uintptr_t) thiz;
        *(uintptr_t *) (rec + 16) = (uintptr_t) a1;
        *(uintptr_t *) (rec + 24) = (uintptr_t) a2;
        void *args[3];
        args[0] = a1;
        args[1] = a2;
        args[2] = a3;
        for (int ai = 0; ai < 3; ai++) {
            unsigned char *dst = rec + 32 + ai * 512;
            void *ap = args[ai];
            if (ap != 0 && isReadable((uintptr_t) ap, 512)) {
                memcpy(dst, ap, 512);
            } else if (ap != 0 && isReadable((uintptr_t) ap, 32)) {
                memcpy(dst, ap, 32);
            }
        }
        g_fillHead = (slot + 1) % FILL_REC_COUNT;
    }
    if (g_fillTramp != 0) {
        ((void (*)(void *, void *, void *, void *)) g_fillTramp)(thiz, a1, a2, a3);
    }
}

static int installFillHook(void) {
    if (g_fillReady) {
        return 1;
    }
    void *h = dlopen("libautonavi.so", RTLD_NOW | RTLD_NOLOAD | RTLD_GLOBAL);
    if (h == 0) {
        h = dlopen("libautonavi.so", RTLD_NOW | RTLD_GLOBAL);
    }
    if (h == 0) {
        return 0;
    }
    FillCtx mi;
    memset(&mi, 0, sizeof(mi));
    dl_iterate_phdr(findLibAutonavi3, &mi);
    if (!mi.found) {
        return 0;
    }
    void *target = (void *) (mi.base + (uintptr_t) FILL_OFF);
    int ok = installInlineHook(target, (void *) fillHook, 6);
    g_fillReady = ok;
    LOGW("installFillHook %s target=%p", ok ? "ok" : "fail", target);
    return ok;
}

JNIEXPORT jboolean JNICALL
Java_com_dsheta_NativeBridge_nativeInstallFillHook(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return installFillHook() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeFillHookCount(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return g_fillCount;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeDumpFill(JNIEnv *env, jclass clazz, jstring path) {
    const char *p = (*env)->GetStringUTFChars(env, path, 0);
    if (p == 0) {
        return -1;
    }
    FILE *f = fopen(p, "wb");
    int written = 0;
    if (f != 0) {
        int total = g_fillCount < FILL_REC_COUNT ? g_fillCount : FILL_REC_COUNT;
        for (int i = 0; i < total; i++) {
            fwrite(g_fillRing[i], 1, FILL_REC_SIZE, f);
            written++;
        }
        fclose(f);
    }
    (*env)->ReleaseStringUTFChars(env, path, p);
    return written;
}
