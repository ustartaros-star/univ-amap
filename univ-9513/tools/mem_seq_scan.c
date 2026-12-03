/* mem_seq_scan.c - find a 32-bit word sequence inside a running process.
 *
 * usage: mem_seq_scan <pid> <hexword>[,<hexword>...] [max-hits]
 * prints the address of each hit plus the 48 words before/after it.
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
    if (argc < 3) { fprintf(stderr, "usage: %s <pid> <hex,h1,h2...> [maxhits]\n", argv[0]); return 2; }
    pid_t pid = atoi(argv[1]);
    uint32_t pat[32]; int plen = 0;
    char *s = strdup(argv[2]);
    for (char *t = strtok(s, ","); t && plen < 32; t = strtok(NULL, ","))
        pat[plen++] = (uint32_t)strtoul(t, NULL, 16);
    int maxhits = (argc > 3) ? atoi(argv[3]) : 10;
    if (load_maps(pid)) return 1;
    uint8_t *buf = malloc(1 << 20);
    if (!buf) return 1;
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
            for (ssize_t k = 0; k + 4 * plen <= got; k += 4) {
                int ok = 1;
                for (int p = 0; p < plen; p++) {
                    uint32_t v; memcpy(&v, buf + k + 4 * p, 4);
                    if (v != pat[p]) { ok = 0; break; }
                }
                if (ok) {
                    uint64_t hit = a + k;
                    printf("HIT 0x%llx path=%s\n", (unsigned long long)hit, maps[i].path);
                    uint64_t from = hit > 0x60 ? hit - 0x60 : 0;
                    uint8_t dump[0x120];
                    if (rmem(pid, from, dump, sizeof(dump)) == (ssize_t)sizeof(dump)) {
                        for (int w = 0; w < 0x120; w += 32) {
                            if (from + w <= hit && hit < from + w + 32) printf(" -> ");
                            else printf("    ");
                            for (int q = 0; q < 32; q += 4) {
                                uint32_t v; memcpy(&v, dump + w + q, 4);
                                printf("%08x ", v);
                            }
                            printf("\n");
                        }
                    }
                    hits++;
                    a = hit + 4; /* continue after hit */
                    goto next_chunk;
                }
            }
            a += got;
        next_chunk: ;
        }
    }
    fprintf(stderr, "done hits=%d\n", hits);
    return 0;
}
