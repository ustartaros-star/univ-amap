/* vtable_probe.c - scan a running process for objects of a class.
 *
 * Reads /proc/<pid>/maps, finds the load base of a library, then scans the
 * process memory (process_vm_readv) for 8-byte words equal to
 * base + vtable_offset (the object vptr). For every hit it prints the object
 * address, the qword at a given field offset and the vtable file-offset of the
 * object stored there - used to identify anonymous GFrame classes at runtime.
 *
 * build: aarch64-linux-android28-clang -static -O2 -o vtable_probe vtable_probe.c
 * run:   ./vtable_probe <pid> <lib-substring> <vptr-file-offset-hex> <field-offset-hex>
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <unistd.h>
#include <fcntl.h>
#include <sys/types.h>
#include <sys/syscall.h>

struct iovec_local { void *iov_base; size_t iov_len; };
#ifndef SYS_process_vm_readv
#define SYS_process_vm_readv 270
#endif
static long sys_process_vm_readv(pid_t pid, struct iovec_local *l, unsigned long liovcnt,
                                 struct iovec_local *r, unsigned long riovcnt, unsigned long flags) {
    return syscall(SYS_process_vm_readv, pid, l, liovcnt, r, riovcnt, flags);
}

#define MAX_MAPS 4096

struct mapent {
    uint64_t start, end;
    int prot;
    char path[256];
};

static struct mapent maps[MAX_MAPS];
static int nmaps;

static int load_maps(pid_t pid) {
    char fn[64];
    snprintf(fn, sizeof(fn), "/proc/%d/maps", pid);
    FILE *f = fopen(fn, "r");
    if (!f) return -1;
    char line[1024];
    nmaps = 0;
    while (fgets(line, sizeof(line), f) && nmaps < MAX_MAPS) {
        unsigned long long s, e;
        char perms[8] = {0};
        char path[256] = {0};
        int n = sscanf(line, "%llx-%llx %7s %*s %*s %*s %255[^\n]", &s, &e, perms, path);
        if (n < 3) continue;
        maps[nmaps].start = s;
        maps[nmaps].end = e;
        maps[nmaps].prot = (strchr(perms, 'r') ? 1 : 0) | (strchr(perms, 'w') ? 2 : 0);
        maps[nmaps].path[0] = 0;
        if (n >= 4) {
            char *p = path;
            while (*p == ' ') p++;
            strncpy(maps[nmaps].path, p, sizeof(maps[nmaps].path) - 1);
        }
        nmaps++;
    }
    fclose(f);
    return 0;
}

static ssize_t rmem(pid_t pid, uint64_t addr, void *buf, size_t len) {
    struct iovec_local local = { buf, len };
    struct iovec_local remote = { (void *)addr, len };
    return (ssize_t)sys_process_vm_readv(pid, &local, 1, &remote, 1, 0);
}

int main(int argc, char **argv) {
    if (argc < 5) {
        fprintf(stderr, "usage: %s <pid> <lib-substr> <vptr-file-offset-hex> <field-offset-hex> [scan-limit-mb]\n", argv[0]);
        return 2;
    }
    pid_t pid = atoi(argv[1]);
    const char *libsub = argv[2];
    uint64_t vptr_off = strtoull(argv[3], NULL, 16);
    uint64_t fld_off = strtoull(argv[4], NULL, 16);
    long limit_mb = (argc > 5) ? atol(argv[5]) : 512;

    if (load_maps(pid) != 0) { perror("maps"); return 1; }

    uint64_t lib_base = 0;
    for (int i = 0; i < nmaps; i++) {
        if (!maps[i].path[0]) continue;
        if (maps[i].start == 0) continue;
        if (strstr(maps[i].path, libsub)) {
            /* first mapping of the file is the load base */
            lib_base = maps[i].start;
            fprintf(stderr, "lib %s base=0x%llx\n", maps[i].path, (unsigned long long)lib_base);
            break;
        }
    }
    if (!lib_base) { fprintf(stderr, "lib not found\n"); return 1; }
    uint64_t target = lib_base + vptr_off;
    fprintf(stderr, "search vptr=0x%llx\n", (unsigned long long)target);

    uint8_t *buf = malloc(1 << 20);
    if (!buf) return 1;
    long scanned_mb = 0;
    int hits = 0;
    for (int i = 0; i < nmaps && scanned_mb < limit_mb; i++) {
        if (!(maps[i].prot & 1)) continue;          /* readable */
        if (maps[i].path[0] && !strstr(maps[i].path, "[heap]") && !strstr(maps[i].path, "anon")) {
            /* still scan app-owned file mappings (data segments) but skip libs themselves */
            if (!strstr(maps[i].path, libsub)) continue;
        }
        uint64_t a = maps[i].start;
        while (a < maps[i].end) {
            size_t chunk = maps[i].end - a;
            if (chunk > (1 << 20)) chunk = (1 << 20);
            fprintf(stderr, "scan 0x%llx len 0x%zx\n", (unsigned long long)a, chunk);
            ssize_t got = rmem(pid, a, buf, chunk);
            if (got <= 0) { a += chunk; continue; }
            for (ssize_t k = 0; k + 8 <= got; k += 8) {
                uint64_t v;
                memcpy(&v, buf + k, 8);
                if (v == target) {
                    uint64_t obj = a + k;
                    uint64_t field = 0;
                    ssize_t g2 = rmem(pid, obj + fld_off, &field, 8);
                    printf("obj=0x%llx field+0x%llx=0x%llx\n",
                           (unsigned long long)obj, (unsigned long long)fld_off,
                           (unsigned long long)(g2 == 8 ? field : 0));
                    if (g2 == 8 && field) {
                        uint64_t vp = 0;
                        if (rmem(pid, field, &vp, 8) == 8)
                            printf("   inner=0x%llx vptr=0x%llx file_off=0x%llx\n",
                                   (unsigned long long)field, (unsigned long long)vp,
                                   (unsigned long long)(vp - lib_base));
                    }
                    /* dump some words for identification */
                    uint64_t words[8] = {0};
                    rmem(pid, obj, words, sizeof(words));
                    printf("   words:");
                    for (int w = 0; w < 8; w++) printf(" %llx", (unsigned long long)words[w]);
                    printf("\n");
                    if (++hits > 40) { printf("(too many hits, stopping)\n"); goto done; }
                }
            }
            a += got;
            scanned_mb += (got >> 20);
        }
    }
done:
    fprintf(stderr, "done, hits=%d\n", hits);
    return 0;
}

