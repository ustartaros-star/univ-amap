/* 服务区在线数据提取 v2：安全搜索 "childInfos" JSON 并完整落盘。
 * 改进：
 *  - 命中后优先向前找 {"code" 起点，找不到再用最近的 {" 起点；
 *  - 候选起点逐个尝试（最多 5 个），失败继续下一个；
 *  - 按 4KB 页读取，页读取失败立即放弃该候选（避免拼出坏 JSON）；
 *  - 全程 vm_readv，坏页不崩溃；带详细日志。
 * 被 dstheta.c 包含。 */

#include <sys/uio.h>
#include <sys/types.h>
extern ssize_t process_vm_readv(pid_t pid, const struct iovec *local_iov,
    unsigned long liovcnt, const struct iovec *remote_iov,
    unsigned long riovcnt, unsigned long flags);


static long vmReadPartial(uintptr_t addr, void *buf, size_t len) {
    struct iovec local;
    struct iovec remote;
    local.iov_base = buf;
    local.iov_len = len;
    remote.iov_base = (void *) addr;
    remote.iov_len = len;
    return (long) process_vm_readv(getpid(), &local, 1, &remote, 1, 0);
}

static int vmRead3(uintptr_t addr, void *buf, size_t len) {
    struct iovec local;
    struct iovec remote;
    local.iov_base = buf;
    local.iov_len = len;
    remote.iov_base = (void *) addr;
    remote.iov_len = len;
    ssize_t n = process_vm_readv(getpid(), &local, 1, &remote, 1, 0);
    return n == (ssize_t) len ? 1 : 0;
}

/* 粗校验：字符串外不允许控制字符；字符串内不允许裸控制字符 */
static int jsonLooksValid(const unsigned char *b, size_t n);

/* 一次性大块读取后做括号匹配（避免逐页读取时的内存回收竞态） */
static size_t extractJson2(uintptr_t start, unsigned char *out, size_t maxBytes) {
    size_t cap = maxBytes + 65536;
    unsigned char *big = (unsigned char *) malloc(cap);
    if (big == 0) {
        return 0;
    }
    long gotBytes = vmReadPartial(start, big, cap);
    if (gotBytes <= 64) {
        free(big);
        return 0;
    }
    size_t avail = (size_t) gotBytes;
    size_t got = 0;
    int depth = 0;
    int inStr = 0;
    int esc = 0;
    int started = 0;
    for (size_t i = 0; i < avail && got < maxBytes; i++) {
        unsigned char c = big[i];
        out[got++] = c;
        if (inStr) {
            if (esc) {
                esc = 0;
            } else if (c == '\\') {
                esc = 1;
            } else if (c == '"') {
                inStr = 0;
            }
            continue;
        }
        if (c == '"') {
            inStr = 1;
        } else if (c == '{') {
            depth++;
            started = 1;
        } else if (c == '}') {
            depth--;
            if (started && depth == 0) {
                free(big);
                return got;
            }
        }
    }
    free(big);
    return got;
}


/* 粗校验：字符串外不允许控制字符；字符串内不允许裸控制字符 */
static int jsonLooksValid(const unsigned char *b, size_t n) {
    int inStr = 0;
    int esc = 0;
    for (size_t i = 0; i < n; i++) {
        unsigned char c = b[i];
        if (inStr) {
            if (esc) {
                esc = 0;
            } else if (c == '\\') {
                esc = 1;
            } else if (c == '"') {
                inStr = 0;
            } else if (c < 0x20) {
                return 0;
            }
        } else {
            if (c == '"') {
                inStr = 1;
            } else if (c < 0x20 && c != '\n' && c != '\r' && c != '\t') {
                return 0;
            }
        }
    }
    return 1;
}

JNIEXPORT jint JNICALL
Java_com_dsheta_NativeBridge_nativeExtractSapaJson(JNIEnv *env, jclass clazz,
                                                   jstring needle, jstring verifyName,
                                                   jstring outPath, jint maxBytes) {
    const char *nd = (*env)->GetStringUTFChars(env, needle, 0);
    const char *vn = (*env)->GetStringUTFChars(env, verifyName, 0);
    const char *op = (*env)->GetStringUTFChars(env, outPath, 0);
    if (nd == 0 || op == 0) {
        return -3;
    }
    int ndLen = (int) strlen(nd);
    int vnLen = vn != 0 ? (int) strlen(vn) : 0;
    FILE *maps = fopen("/proc/self/maps", "r");
    if (maps == 0) {
        (*env)->ReleaseStringUTFChars(env, needle, nd);
        if (vn) (*env)->ReleaseStringUTFChars(env, verifyName, vn);
        (*env)->ReleaseStringUTFChars(env, outPath, op);
        return -1;
    }
    unsigned char *chunk = (unsigned char *) malloc(65536);
    unsigned char *back = (unsigned char *) malloc(65536);
    unsigned char *buf = (unsigned char *) malloc((size_t) maxBytes + 1);
    unsigned char *bestBuf = (unsigned char *) malloc((size_t) maxBytes + 1);
    size_t bestLen = 0;
    int rc = -1;
    int hitCount = 0;
    char line[512];
    while (fgets(line, sizeof(line), maps) != 0) {
        unsigned long long s = 0, e = 0;
        char perms[8];
        if (sscanf(line, "%llx-%llx %7s", &s, &e, perms) != 3) {
            continue;
        }
        if (perms[0] != 'r' || e <= s || e - s > (512ull * 1024 * 1024)) {
            continue;
        }
        /* 只扫匿名内存：带 '/' 的是文件映射（lib/jar/apk），跳过可快一个数量级 */
        if (strchr(line, '/') != 0) {
            continue;
        }
        for (uintptr_t p = (uintptr_t) s; p + 32 < (uintptr_t) e; p += 65536) {
            size_t len = (size_t) ((uintptr_t) e - p);
            if (len > 65536) {
                len = 65536;
            }
            if (!vmRead3(p, chunk, len)) {
                continue;
            }
            for (size_t off = 0; off + (size_t) ndLen < len; off++) {
                if (memcmp(chunk + off, nd, (size_t) ndLen) != 0) {
                    continue;
                }
                uintptr_t hit = p + off;
                hitCount++;
                if (hitCount > 300) {
                    goto done;
                }
                /* 向前读 32KB 找候选起点 */
                uintptr_t bs = hit > 32768 ? hit - 32768 : (uintptr_t) s;
                size_t blen = (size_t) (hit - bs);
                if (blen > 32768) {
                    blen = 32768;
                }
                if (blen < 8 || !vmRead3(bs, back, blen)) {
                    continue;
                }
                /* 收集候选：从近到远，最多 5 个 */
                uintptr_t cands[5];
                int ncand = 0;
                for (long q = (long) blen - 8; q >= 0 && ncand < 5; q--) {
                    if (back[q] == '{' && back[q + 1] == '"') {
                        cands[ncand++] = bs + (uintptr_t) q;
                    }
                }
                for (int ci = 0; ci < ncand; ci++) {
                    size_t n = extractJson2(cands[ci], buf, (size_t) maxBytes);
                    if (n < 256) {
                        continue;
                    }
                    /* 必须是包含 poiInfos 的完整响应，而不是 basicInfo 小对象 */
                    int hasPoiInfos = 0;
                    for (size_t k = 0; k + 8 <= n; k++) {
                        if (memcmp(buf + k, "poiInfos", 8) == 0) {
                            hasPoiInfos = 1;
                            break;
                        }
                    }
                    if (!hasPoiInfos) {
                        continue;
                    }
                    int found = 1;
                    if (vnLen > 0) {
                        found = 0;
                        for (size_t k = 0; k + (size_t) vnLen <= n; k++) {
                            if (memcmp(buf + k, vn, (size_t) vnLen) == 0) {
                                found = 1;
                                break;
                            }
                        }
                    }
                    if (!found) {
                        continue;
                    }
                    if (jsonLooksValid(buf, n) && n > bestLen) {
                        memcpy(bestBuf, buf, n);
                        bestLen = n;
                    }
                }
            }
        }
    }
done:
    if (bestLen > 0) {
        FILE *out = fopen(op, "wb");
        if (out != 0) {
            fwrite(bestBuf, 1, bestLen, out);
            fclose(out);
        }
        rc = (int) bestLen;
        LOGW("extractSapaJson ok len=%d hits=%d", (int) bestLen, hitCount);
    }
    if (rc < 0) {
        LOGW("extractSapaJson failed needle=%s name=%s hits=%d", nd, vnLen > 0 ? vn : "", hitCount);
    }
    free(chunk);
    free(back);
    free(buf);
    free(bestBuf);
    fclose(maps);
    (*env)->ReleaseStringUTFChars(env, needle, nd);
    if (vn != 0) {
        (*env)->ReleaseStringUTFChars(env, verifyName, vn);
    }
    (*env)->ReleaseStringUTFChars(env, outPath, op);
    return rc;
}
