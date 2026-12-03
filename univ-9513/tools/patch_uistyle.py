"""Patch libGAdaptor.so so that the ext-screen UI style / projection size become fixed values.

GAda_GetExtScreenUIStyle(int* out):  0x1423b4 mov w0,#30008; bl cfg; 0x1423bc mov w8,w0
GAda_GetExtScreenUISize (int* out):  0x1423e4 mov w0,#30009; bl cfg; 0x1423ec mov w8,w0

We replace the two `mov w8,w0` instructions with `movz w8,#imm`, which forces
largeScreenMode = GetScreenMode(uiStyle, projectionSize):
    (2,1)->1   (2,3)->2   (1,1)->3   (1,3)->4   else 0
"""
import struct
import sys

PATCH_SITES = [0x1423BC, 0x1423EC]


def vaddr_to_off(data, vaddr):
    e_phoff = struct.unpack_from('<Q', data, 0x20)[0]
    e_phentsize = struct.unpack_from('<H', data, 0x36)[0]
    e_phnum = struct.unpack_from('<H', data, 0x38)[0]
    for i in range(e_phnum):
        off = e_phoff + i * e_phentsize
        p_type = struct.unpack_from('<I', data, off)[0]
        if p_type != 1:  # PT_LOAD
            continue
        p_offset = struct.unpack_from('<Q', data, off + 0x08)[0]
        p_vaddr = struct.unpack_from('<Q', data, off + 0x10)[0]
        p_filesz = struct.unpack_from('<Q', data, off + 0x20)[0]
        if p_vaddr <= vaddr < p_vaddr + p_filesz:
            return p_offset + (vaddr - p_vaddr)
    raise SystemExit('vaddr 0x%x not mapped' % vaddr)


def movz_w8(imm):
    return struct.pack('<I', 0x52800008 | ((imm & 0xFFFF) << 5))


def main():
    src, dst, style, size = sys.argv[1:5]
    style, size = int(style), int(size)
    with open(src, 'rb') as f:
        data = bytearray(f.read())
    for site, imm in zip(PATCH_SITES, (style, size)):
        off = vaddr_to_off(data, site)
        old = bytes(data[off:off + 4])
        if old != b'\xe8\x03\x00\x2a':
            raise SystemExit('unexpected bytes at 0x%x: %s' % (site, old.hex()))
        data[off:off + 4] = movz_w8(imm)
        print('patched 0x%x -> movz w8,#%d' % (site, imm))
    with open(dst, 'wb') as f:
        f.write(data)
    print('written', dst, 'style=%d size=%d' % (style, size))


if __name__ == '__main__':
    main()
