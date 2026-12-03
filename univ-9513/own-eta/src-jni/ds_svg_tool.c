#include <dirent.h>
/* SVG 图标抓取与渲染：
 * 1) hookLoadSvg 里把 svg buffer 落盘（svg_XX_len.bin）；
 * 2) nativeRenderSvgAll：调用 libGFrame 导出的 parserAsvg 把每个 svg 渲染成 BMP。
 * 被 dstheta.c 包含（在 ds_asvg_hook.c 之后包含，使用其 helper）。 */

char g_svgDir[512];
static volatile int g_svgDumpCount = 0;

static void dumpSvgBuffer(const void *data, uint32_t len) {
    if (g_svgDir[0] == 0 || data == 0 || len == 0 || len > 200000) {
        return;
    }
    int n = __sync_add_and_fetch(&g_svgDumpCount, 1);
    if (n > 200) {
        return;
    }
    char path[640];
    snprintf(path, sizeof(path), "%s/svg_%03d_%u.bin", g_svgDir, n, len);
    FILE *f = fopen(path, "wb");
    if (f != 0) {
        fwrite(data, 1, len, f);
        fclose(f);
    }
}

/* ---------- BMP 写出 ---------- */
static void writeBmp32(const char *path, const unsigned char *rgba, int w, int h) {
    if (path == 0 || rgba == 0 || w <= 0 || h <= 0) {
        return;
    }
    FILE *f = fopen(path, "wb");
    if (f == 0) {
        return;
    }
    int rowSize = w * 4;
    int dataSize = rowSize * h;
    unsigned char hdr[54];
    memset(hdr, 0, sizeof(hdr));
    hdr[0] = 'B';
    hdr[1] = 'M';
    int fileSize = 54 + dataSize;
    memcpy(hdr + 2, &fileSize, 4);
    int off = 54;
    memcpy(hdr + 10, &off, 4);
    int dib = 40;
    memcpy(hdr + 14, &dib, 4);
    memcpy(hdr + 18, &w, 4);
    int negH = -h;
    memcpy(hdr + 22, &negH, 4);
    short planes = 1;
    memcpy(hdr + 26, &planes, 2);
    short bpp = 32;
    memcpy(hdr + 28, &bpp, 2);
    memcpy(hdr + 34, &dataSize, 4);
    fwrite(hdr, 1, 54, f);
    for (int y = 0; y < h; y++) {
        for (int x = 0; x < w; x++) {
            const unsigned char *p = rgba + (y * w + x) * 4;
            unsigned char px[4];
            px[0] = p[2];
            px[1] = p[1];
            px[2] = p[0];
            px[3] = p[3];
            fwrite(px, 1, 4, f);
        }
    }
    fclose(f);
}

/* ---------- 渲染 ---------- */
typedef int (*ParserAsvgRenderFn)(const void *name, const void *data, uint32_t len,
                                  void *sizeRef, void *outPtrRef,
                                  void *colorTypeRef, void *boolRef);

static void renderOneSvg(const char *inPath, const char *outPath) {
    FILE *f = fopen(inPath, "rb");
    if (f == 0) {
        return;
    }
    fseek(f, 0, SEEK_END);
    long sz = ftell(f);
    fseek(f, 0, SEEK_SET);
    if (sz <= 0 || sz > 200000) {
        fclose(f);
        return;
    }
    unsigned char *buf = (unsigned char *) malloc((size_t) sz);
    if (buf == 0) {
        fclose(f);
        return;
    }
    if (fread(buf, 1, (size_t) sz, f) != (size_t) sz) {
        fclose(f);
        free(buf);
        return;
    }
    fclose(f);

    void *h = dlopen("libGFrame.so", RTLD_NOW | RTLD_NOLOAD | RTLD_GLOBAL);
    if (h == 0) {
        h = dlopen("libGFrame.so", RTLD_NOW | RTLD_GLOBAL);
    }
    ParserAsvgRenderFn fn = 0;
    if (h != 0) {
        fn = (ParserAsvgRenderFn) dlsym(h,
                "_ZN9GNS_FRAME13CGImageHelper10parserAsvgERK8CGStringPKhjRN3GPI6CGSizeERPhR12EGColorType_Rb");
    }
    if (fn == 0) {
        free(buf);
        return;
    }
    unsigned char nameObj[64];
    memset(nameObj, 0, sizeof(nameObj));
    float sizeRef[4];
    memset(sizeRef, 0, sizeof(sizeRef));
    unsigned char *outPtr = 0;
    int colorType = 0;
    unsigned char hasAlpha = 0;
    int ok = fn(nameObj, buf, (uint32_t) sz, sizeRef, &outPtr, &colorType, &hasAlpha);
    LOGW("renderOneSvg %s src=%ld ok=%d size=%.1fx%.1f colorType=0x%x hasAlpha=%d out=%p",
         inPath, sz, ok, sizeRef[0], sizeRef[1], colorType, hasAlpha, outPtr);
    if (outPtr != 0) {
        int w = (int) sizeRef[0];
        int h = (int) sizeRef[1];
        if (w > 0 && h > 0 && w <= 1024 && h <= 1024) {
            writeBmp32(outPath, outPtr, w, h);
        }
        free(outPtr);
    }
    free(buf);
}

JNIEXPORT jboolean JNICALL
Java_com_dsheta_NativeBridge_nativeSetSvgDumpDir(JNIEnv *env, jclass clazz, jstring dir) {
    if (dir == 0) {
        return JNI_FALSE;
    }
    const char *d = (*env)->GetStringUTFChars(env, dir, 0);
    if (d != 0) {
        strncpy(g_svgDir, d, sizeof(g_svgDir) - 1);
        (*env)->ReleaseStringUTFChars(env, dir, d);
    }
    return JNI_TRUE;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeRenderSvgAll(JNIEnv *env, jclass clazz,
                                               jstring inDir, jstring outDir) {
    if (inDir == 0 || outDir == 0) {
        return -1;
    }
    const char *in = (*env)->GetStringUTFChars(env, inDir, 0);
    const char *out = (*env)->GetStringUTFChars(env, outDir, 0);
    if (in == 0 || out == 0) {
        return -2;
    }
    char cmd[600];
    snprintf(cmd, sizeof(cmd), "mkdir -p %s", out);
    if (system(cmd) != 0) {
        /* ignore */
    }
    int rendered = 0;
    for (int i = 1; i <= 200; i++) {
        /* 目录里文件名含长度，扫描目录更靠谱：这里用 readdir 实现 */
        (void) i;
        break;
    }
    DIR *dir = opendir(in);
    if (dir != 0) {
        struct dirent *de;
        while ((de = readdir(dir)) != 0) {
            if (de->d_name[0] == '.') {
                continue;
            }
            if (strncmp(de->d_name, "svg_", 4) != 0) {
                continue;
            }
            char inPath[1200];
            char outPath[1200];
            snprintf(inPath, sizeof(inPath), "%s/%s", in, de->d_name);
            snprintf(outPath, sizeof(outPath), "%s/%s.bmp", out, de->d_name);
            renderOneSvg(inPath, outPath);
            rendered++;
        }
        closedir(dir);
    }
    (*env)->ReleaseStringUTFChars(env, inDir, in);
    (*env)->ReleaseStringUTFChars(env, outDir, out);
    LOGW("renderSvgAll rendered=%d in=%s", rendered, in);
    return rendered;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeSvgDumpCount(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return g_svgDumpCount;
}
