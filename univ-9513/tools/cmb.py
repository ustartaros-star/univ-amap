"""Parser for Amap 'cmb' UI resource packages (libcmb_*Package.so).

Container layout (verified on libcmb_InstrumentPannelLargePackage.so / libcmb_TbtPackage.so):
  file offset 0x1000:
    u32 hdr0            (0x27 or 0x39 - header length incl. following blocks)
    u32 dataStart       (offset of first resource payload, relative to container)
    u32 version         (1)
    [u32 len][package name]
    [u32 len][version string "v.x.y.z"]
    [u32 blockLen][u32 nameLen][package name][u32 tocSize]
    TOC: (tocSize-4)//16 entries x 16 bytes: [nameHash][offset][size][type]
    payloads...
  type: 0=JSON  1=string pool  2=PNG  3=binary (layout / shape)  7=big data

String pool (type 1):
    u32 0x518 magic, u32 size, u32 version(3), u32 0,
    ... (varies) ... u32 count, u32 offsets[count] (relative to strings base),
    base = offsets end, NUL-terminated strings.

Layout binary (type 3):
    u32 0x518 magic, u32 size, u32 version(3), u32 0, u32 0,
    u32 stringAreaLen, u32 stringCount, u32 offsets[count] (relative to base),
    base = 0x1C + 4*count, NUL-terminated class names,
    then node data.
"""
import struct


class CmbPackage:
    def __init__(self, path):
        self.path = path
        self.data = open(path, 'rb').read()
        self.base = self._find_container()
        self.entries = self._parse_toc()

    # ------------------------------------------------------------------ header
    def _find_container(self):
        # heuristic: container starts at 0x1000 in Amap packages
        for base in (0x1000, 0x0):
            try:
                if self._looks_like_container(base):
                    return base
            except Exception:
                pass
        raise ValueError('container not found in %s' % self.path)

    def _looks_like_container(self, base):
        u32 = lambda o: struct.unpack_from('<I', self.data, base + o)[0]
        if u32(8) != 1:
            return False
        name_len = u32(0x0C)
        if not (1 <= name_len <= 64):
            return False
        name = self.data[base + 0x10:base + 0x10 + name_len]
        return all(32 <= c < 127 for c in name)

    def _parse_toc(self):
        base = self.base
        u32 = lambda o: struct.unpack_from('<I', self.data, base + o)[0]
        o = 0x0C
        name_len = u32(o); o += 4 + name_len
        ver_len = u32(o); o += 4 + ver_len
        block_len = u32(o); o += 4
        name_len2 = u32(o); o += 4
        o += name_len2
        toc_size = u32(o); o += 4
        toc_off = o
        n = max(0, (toc_size - 4) // 16)
        entries = []
        for i in range(n):
            h, off, sz, ty = struct.unpack_from('<IIII', self.data, base + toc_off + 16 * i)
            entries.append(dict(index=i, h=off if False else h, off=off, size=sz, type=ty,
                                data=self.data[base + off:base + off + sz]))
        return entries


def parse_string_pool(payload):
    """type 1 payload -> list of strings (or None)."""
    if len(payload) < 0x28 or struct.unpack_from('<I', payload, 0)[0] != 0x518:
        return None
    for count_off in (0x20, 0x24, 0x1C, 0x28, 0x2C):
        n = struct.unpack_from('<I', payload, count_off)[0]
        if not (1 <= n <= 5000):
            continue
        arr = count_off + 4
        base = arr + 4 * n
        if base >= len(payload):
            continue
        try:
            offs = [struct.unpack_from('<I', payload, arr + 4 * i)[0] for i in range(n)]
        except struct.error:
            continue
        if offs[0] != 0 or any(offs[i] >= offs[i + 1] for i in range(n - 1)):
            continue
        strs, ok = [], True
        for O in offs:
            pos = base + O
            if pos >= len(payload):
                ok = False; break
            end = payload.find(b'\0', pos)
            if end < 0:
                ok = False; break
            s = payload[pos:end]
            if not s or not all(32 <= c < 127 for c in s):
                ok = False; break
            strs.append(s.decode('latin1'))
        if ok and strs:
            return strs
    return None


def parse_layout_header(payload):
    """type 3 layout payload -> dict(magic,size,version,stringAreaLen,classes,node_off)"""
    if len(payload) < 0x20 or struct.unpack_from('<I', payload, 0)[0] != 0x518:
        return None
    size, version = struct.unpack_from('<II', payload, 4)
    if version != 3:
        return None
    str_area_len, count = struct.unpack_from('<II', payload, 0x14)
    if not (1 <= count <= 500):
        return None
    arr = 0x1C
    base = arr + 4 * count
    if base >= len(payload):
        return None
    classes, ok = [], True
    for i in range(count):
        O = struct.unpack_from('<I', payload, arr + 4 * i)[0]
        pos = base + O
        if pos >= len(payload):
            ok = False; break
        end = payload.find(b'\0', pos)
        if end < 0:
            ok = False; break
        s = payload[pos:end].decode('latin1', 'replace')
        if not all(32 <= ord(c) < 127 for c in s):
            ok = False; break
        classes.append(s)
    if not ok or not classes:
        return None
    node_off = base + str_area_len
    # align up to 4
    node_off = (node_off + 3) & ~3
    return dict(magic=0x518, size=size, version=version, stringAreaLen=str_area_len,
                classes=classes, node_off=node_off)


if __name__ == '__main__':
    import sys
    pkg = CmbPackage(sys.argv[1])
    print('container base 0x%x, %d entries' % (pkg.base, len(pkg.entries)))
    for e in pkg.entries:
        kind = {0: 'json', 1: 'pool', 2: 'png', 3: 'bin', 7: 'big'}.get(e['type'], '?')
        info = ''
        if e['type'] == 1:
            s = parse_string_pool(e['data'])
            info = 'pool n=%d %s' % (len(s), s[:2]) if s else 'pool ???'
        elif e['type'] == 3:
            h = parse_layout_header(e['data'])
            info = ('layout classes=%d node_off=0x%x first=%s' %
                    (len(h['classes']), h['node_off'], h['classes'][0][-30:])) if h else 'bin ???'
        print('  [%2d] %-4s off=0x%06x size=%6d %s' % (e['index'], kind, e['off'], e['size'], info))
"""Append writer to cmb.py: rebuild container and ELF wrapper."""
import struct, shutil, os

def rebuild_container(pkg, replacements=None):
    """Return new container bytes. replacements: {entry_index: bytes}."""
    replacements = replacements or {}
    d = pkg.data
    base = pkg.base
    # --- header region (container start .. TOC start) ---
    u32 = lambda o: struct.unpack_from('<I', d, base + o)[0]
    o = 0x0C
    name_len = u32(o); o += 4 + name_len
    ver_len = u32(o); o += 4 + ver_len
    o += 4                      # block len
    name_len2 = u32(o); o += 4
    o += name_len2
    toc_size = u32(o); o += 4
    toc_off = o
    n = (toc_size - 4) // 16
    header = bytearray(d[base:base + toc_off])
    data_start = u32(4)
    assert toc_off + toc_size <= data_start, 'unexpected data start'
    # --- payloads, packed with 4-byte alignment from data_start ---
    hdr_size = len(header)
    out = bytearray(header)
    out += bytearray(toc_size)          # placeholder TOC
    out += bytes(data_start - len(out)) # padding to data start
    toc = []
    for i, e in enumerate(pkg.entries):
        payload = replacements.get(i, d[base + e['off']:base + e['off'] + e['size']])
        while len(out) % 4:
            out.append(0)
        toc.append((e['h'], len(out), len(payload), e['type']))
        out += payload
    # --- write TOC ---
    for i, (h, off, sz, ty) in enumerate(toc):
        struct.pack_into('<IIII', out, hdr_size + 16 * i, h, off, sz, ty)
    # trailing 4 bytes of the toc block (original had a terminator word)
    orig_tail = d[base + toc_off + 16 * n: base + toc_off + toc_size]
    out[hdr_size + 16 * n: hdr_size + 16 * n + 4] = orig_tail[:4].ljust(4, b'\0')
    return bytes(out)


def rebuild_package(pkg, replacements=None, out_path=None):
    """Rebuild the whole libcmb_*.so (ELF stub + container) and write it."""
    new_container = rebuild_container(pkg, replacements)
    orig = pkg.data
    old_cont_size = len(orig) - pkg.base  # not exact if trailing sections exist
    # keep the original bytes before the container and after it (comment/shstrtab/section headers)
    head = orig[:pkg.base]
    # find the end of the original container = start of .comment (first non-container data)
    # we locate it via the ELF section table: the section right after .data
    e_shoff = struct.unpack_from('<Q', orig, 0x28)[0]
    e_shentsize = struct.unpack_from('<H', orig, 0x3A)[0]
    e_shnum = struct.unpack_from('<H', orig, 0x3C)[0]
    secs = []
    for i in range(e_shnum):
        off = e_shoff + i * e_shentsize
        nameoff, typ = struct.unpack_from('<II', orig, off)
        addr, soff, size = struct.unpack_from('<QQQ', orig, off + 0x10)
        secs.append(dict(i=i, nameoff=nameoff, type=typ, addr=addr, off=soff, size=size, hdr_off=off))
    data_sec = [s for s in secs if s['type'] == 1 and s['off'] == pkg.base]
    assert data_sec, 'cannot find .data section'
    data_sec = data_sec[0]
    cont_end_old = data_sec['off'] + data_sec['size']
    # sanity: container size should be data_sec size
    tail_secs = [s for s in secs if s['off'] >= cont_end_old and s['size'] > 0]
    tail_bytes = b''
    tail_map = []
    pos = cont_end_old
    for s in sorted(tail_secs, key=lambda x: x['off']):
        if s['off'] > pos:
            tail_bytes += orig[pos:s['off']]
        rel = len(tail_bytes)
        tail_bytes += orig[s['off']:s['off'] + s['size']]
        tail_map.append((s, rel))
        pos = s['off'] + s['size']
    # rebuild file
    body = bytearray(head)
    body += new_container
    body += tail_bytes
    body += bytes((-len(body)) % 8)
    new_shoff = len(body)
    body += bytes(e_shnum * e_shentsize)
    # patch section headers
    for s in secs:
        off = new_shoff + s['i'] * e_shentsize
        if s['i'] == data_sec['i']:
            struct.pack_into('<QQQ', body, off + 0x10, data_sec['addr'], pkg.base, len(new_container))
        elif s in [t[0] for t in tail_map]:
            rel = [t[1] for t in tail_map if t[0] is s][0]
            struct.pack_into('<Q', body, off + 0x18, cont_end_old + rel)
        else:
            struct.pack_into('<Q', body, off + 0x18, s['off'])
    # patch ELF header e_shoff
    struct.pack_into('<Q', body, 0x28, new_shoff)
    # patch PT_LOAD segments that cover the data (recompute filesz/memsz for the segment whose vaddr == offset)
    e_phoff = struct.unpack_from('<Q', body, 0x20)[0]
    e_phentsize = struct.unpack_from('<H', body, 0x36)[0]
    e_phnum = struct.unpack_from('<H', body, 0x38)[0]
    for i in range(e_phnum):
        off = e_phoff + i * e_phentsize
        p_type, p_flags = struct.unpack_from('<II', body, off)
        p_off, p_vaddr, p_paddr, p_filesz, p_memsz = struct.unpack_from('<QQQQQ', body, off + 8)
        if p_type == 1 and p_vaddr == p_off and p_off + p_filesz >= data_sec['off']:
            new_filesz = p_off + p_filesz - (cont_end_old - data_sec['size']) + (len(new_container) - data_sec['size'])
            new_filesz = (pkg.base + len(new_container)) - p_off
            struct.pack_into('<QQ', body, off + 0x20, new_filesz, new_filesz)
    if out_path:
        open(out_path, 'wb').write(body)
    return bytes(body)
