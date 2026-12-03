/* obj_scan.c - find objects in a running process by vptr and dump their memory.
 *
 * usage: obj_scan <pid> <vptr-file-offset-hex> <words> [max-hits] [lib-substr]
 * The vptr address is computed as: load_base(lib) + vptr_file_offset.
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <unistd.h>
#include <sys/types.h>
#include <sys/syscall.h>

struct iovec_local { void *iov_base; size_t iov_len; };
#ifndef SYS_process_vm_readv
#define SYS_process_vm_readv 270
#endif
static ssize_t rmem(pid_t pid, uint64_t addr, void *buf, size_t len) {
    struct iovec_local l = { buf, len }, r = { (void *)addr, len };
    return (ssize_t)syscall(SYS_process_vm_readv, pid, &l, 1, &r, 1, 0);
}

struct mapent { uint64_t start, end; int prot; char path[256]; };
static struct mapent maps[8192];
static int nmaps;
static int load_maps(pid_t pid) {
    char fn[64]; snprintf(fn, sizeof(fn), "/proc/%d/maps", pid);
    FILE *f = fopen(fn, "r"); if (!f) return -1;
    char line[1024]; nmaps = 0;
    while (fgets(line, sizeof(line), f) && nmaps < 8192) {
        unsigned long long s, e; char perms[8] = {0}, path[256] = {0};
        int n = sscanf(line, "%llx-%llx %7s %*s %*s %*s %255[^\n]", &s, &e, perms, path);
        if (n < 3) continue;
        maps[nmaps].start = s; maps[nmaps].end = e;
        maps[nmaps].prot = (strchr(perms, 'r') ? 1 : 0) | (strchr(perms, 'w') ? 2 : 0);
        strncpy(maps[nmaps].path, path, sizeof(maps[nmaps].path) - 1);
        nmaps++;
    }
    fclose(f); return 0;
}

int main(int argc, char **argv) {
    if (argc < 4) { fprintf(stderr, "usage: %s <pid> <vptr-off-hex> <words> [maxhits] [libsub]\n", argv[0]); return 2; }
    pid_t pid = atoi(argv[1]);
    uint64_t vptr_off = strtoull(argv[2], NULL, 16);
    int words = atoi(argv[3]);
    int maxhits = (argc > 4) ? atoi(argv[4]) : 8;
    const char *libsub = (argc > 5) ? argv[5] : "libGFrame.so";
    if (load_maps(pid)) return 1;
    uint64_t base = 0;
    for (int i = 0; i < nmaps; i++) {
        if (strstr(maps[i].path, libsub)) { base = maps[i].start; break; }
    }
    if (!base) { fprintf(stderr, "lib not found\n"); return 1; }
    uint64_t target = base + vptr_off;
    fprintf(stderr, "base=0x%llx target=0x%llx\n", (unsigned long long)base, (unsigned long long)target);
    uint8_t *buf = malloc(1 << 20);
    int hits = 0;
    for (int i = 0; i < nmaps && hits < maxhits; i++) {
        if (!(maps[i].prot & 1)) continue;
        if (maps[i].path[0] &&
            !strstr(maps[i].path, "[heap]") && !strstr(maps[i].path, "anon") &&
            !strstr(maps[i].path, "[stack]")) continue;
        uint64_t a = maps[i].start;
        while (a < maps[i].end && hits < maxhits) {
            size_t chunk = maps[i].end - a; if (chunk > (1 << 20)) chunk = (1 << 20);
            ssize_t got = rmem(pid, a, buf, chunk);
            if (got <= 0) { a += chunk; continue; }
            for (ssize_t k = 0; k + 8 <= got; k += 8) {
                uint64_t v; memcpy(&v, buf + k, 8);
                if (v != target) continue;
                uint64_t obj = a + k;
                printf("OBJ 0x%llx path=%s\n", (unsigned long long)obj, maps[i].path);
                uint8_t dump[8 * 64];
                ssize_t got2 = rmem(pid, obj, dump, sizeof(dump));
                int n = (got2 > 0) ? (int)(got2 / 4) : 0;
                if (n > words) n = words;
                for (int w = 0; w < n; w++) {
                    uint32_t val; memcpy(&val, dump + 4 * w, 4);
                    printf("%08x ", val);
                    if ((w + 1) % 8 == 0) printf("\n");
                }
                printf("\n");
                hits++;
                a = obj + 8;
                goto nextchunk;
            }
            a += got;
        nextchunk: ;
        }
    }
    fprintf(stderr, "done hits=%d\n", hits);
    return 0;
}
