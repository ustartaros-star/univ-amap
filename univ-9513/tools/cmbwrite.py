"""Writer for Amap 'cmb' package (.so) resource containers.

rebuild_container(): repack payloads (TOC offsets/sizes updated).
rebuild_package():   same + fix the ELF stub (.data size, following section
                     offsets, PT_LOAD filesz/memsz, e_shoff).
"""
import struct


def _u32(d, o):
    return struct.unpack_from('<I', d, o)[0]


def _u64(d, o):
    return struct.unpack_from('<Q', d, o)[0]


def rebuild_container(pkg, replacements=None):
    replacements = replacements or {}
    d = pkg.data
    base = pkg.base
    o = 0x0C
    name_len = _u32(d, base + o); o += 4 + name_len
    ver_len = _u32(d, base + o); o += 4 + ver_len
    o += 4
    name_len2 = _u32(d, base + o); o += 4
    o += name_len2
    toc_size = _u32(d, base + o); o += 4
    toc_off = o
    n = (toc_size - 4) // 16
    data_start = _u32(d, base + 4)
    header = bytearray(d[base:base + toc_off])
    out = bytearray(header)
    out += bytearray(toc_size)
    if len(out) < data_start:
        out += bytes(data_start - len(out))
    toc = []
    for i, e in enumerate(pkg.entries):
        payload = replacements.get(i, d[base + e['off']:base + e['off'] + e['size']])
        while len(out) % 4:
            out.append(0)
        toc.append((e['h'], len(out), len(payload), e['type']))
        out += payload
    for i, (h, off, sz, ty) in enumerate(toc):
        struct.pack_into('<IIII', out, len(header) + 16 * i, h, off, sz, ty)
    orig_tail = d[base + toc_off + 16 * n: base + toc_off + toc_size]
    out[len(header) + 16 * n: len(header) + 16 * n + 4] = orig_tail[:4].ljust(4, b'\0')
    return bytes(out)


def rebuild_package(pkg, replacements=None, out_path=None):
    new_container = rebuild_container(pkg, replacements)
    orig = pkg.data
    e_shoff = _u64(orig, 0x28)
    e_shentsize = struct.unpack_from('<H', orig, 0x3A)[0]
    e_shnum = struct.unpack_from('<H', orig, 0x3C)[0]
    e_phoff = _u64(orig, 0x20)
    e_phentsize = struct.unpack_from('<H', orig, 0x36)[0]
    e_phnum = struct.unpack_from('<H', orig, 0x38)[0]

    secs = []
    for i in range(e_shnum):
        rec_off = e_shoff + i * e_shentsize
        rec = bytearray(orig[rec_off:rec_off + e_shentsize])
        typ = struct.unpack_from('<I', rec, 4)[0]
        sh_off = struct.unpack_from('<Q', rec, 0x18)[0]
        sh_size = struct.unpack_from('<Q', rec, 0x20)[0]
        secs.append(dict(i=i, rec=rec, type=typ, off=sh_off, size=sh_size))

    data_sec = None
    for s in secs:
        if s['type'] == 1 and s['off'] == pkg.base and s['size'] > 0:
            data_sec = s
            break
    if data_sec is None:
        # fallback: largest PROGBITS at pkg.base
        cands = [s for s in secs if s['off'] == pkg.base]
        data_sec = max(cands, key=lambda s: s['size'])
    cont_old_end = data_sec['off'] + data_sec['size']
    delta = len(new_container) - data_sec['size']

    # bytes between end of container and the section header table (comment, shstrtab, gaps)
    tail = bytearray(orig[cont_old_end:e_shoff])

    body = bytearray(orig[:pkg.base])
    body += new_container
    tail_start = len(body)
    body += tail
    body += bytes((-len(body)) % 8)
    new_shoff = len(body)
    for s in secs:
        rec = bytearray(s['rec'])
        if s['i'] == data_sec['i']:
            struct.pack_into('<Q', rec, 0x20, len(new_container))
        elif s['off'] >= cont_old_end and s['size'] > 0:
            new_off = tail_start + (s['off'] - cont_old_end)
            struct.pack_into('<Q', rec, 0x18, new_off)
        body += rec
    struct.pack_into('<Q', body, 0x28, new_shoff)

    # PT_LOAD covering the container
    for i in range(e_phnum):
        off = e_phoff + i * e_phentsize
        p_type = struct.unpack_from('<I', body, off)[0]
        if p_type != 1:
            continue
        p_off, p_vaddr, p_paddr, p_filesz, p_memsz = struct.unpack_from('<QQQQQ', body, off + 8)
        if p_off <= pkg.base < p_off + p_filesz:
            new_filesz = p_filesz + delta
            new_memsz = p_memsz + delta
            struct.pack_into('<QQ', body, off + 0x20, new_filesz, new_memsz)
    if out_path:
        with open(out_path, 'wb') as f:
            f.write(body)
    return bytes(body)


def patch_entry(pkg, index, new_payload):
    """Return new package bytes with one resource payload replaced."""
    return rebuild_package(pkg, {index: new_payload})
