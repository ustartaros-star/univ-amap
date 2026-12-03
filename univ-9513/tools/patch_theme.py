"""Force AutoConfigScreenMode::GetCurrentScreenTheme() to a fixed value.

libCommon.so  vaddr 0x101e220:  2a1303e0  mov w0, w19   (return screenTheme)
                      -> 52800000 | (theme<<5)   movz w0, #theme

theme values observed in the HMI switch (libInstrumentPannelLarge.so 0x55cf4):
    1 -> generic/minimal    2 -> GuideInfoCard layout A
    3 -> GuideInfoCard layout B    4 -> GuideInfoCard layout C
"""
import struct
import sys

SITE = 0x101E220


def vaddr_to_off(data, vaddr):
    e_phoff = struct.unpack_from('<Q', data, 0x20)[0]
    e_phentsize = struct.unpack_from('<H', data, 0x36)[0]
    e_phnum = struct.unpack_from('<H', data, 0x38)[0]
    for i in range(e_phnum):
        off = e_phoff + i * e_phentsize
        if struct.unpack_from('<I', data, off)[0] != 1:
            continue
        p_off = struct.unpack_from('<Q', data, off + 0x08)[0]
        p_va = struct.unpack_from('<Q', data, off + 0x10)[0]
        p_fs = struct.unpack_from('<Q', data, off + 0x20)[0]
        if p_va <= vaddr < p_va + p_fs:
            return p_off + (vaddr - p_va)
    raise SystemExit('vaddr not mapped')


def main():
    src, dst, theme = sys.argv[1:4]
    theme = int(theme)
    data = bytearray(open(src, 'rb').read())
    off = vaddr_to_off(data, SITE)
    old = bytes(data[off:off + 4])
    if old != b'\xe0\x03\x13\x2a':
        raise SystemExit('unexpected bytes at 0x%x: %s' % (SITE, old.hex()))
    data[off:off + 4] = struct.pack('<I', 0x52800000 | ((theme & 0xFFFF) << 5))
    open(dst, 'wb').write(data)
    print('patched GetCurrentScreenTheme -> %d (%s)' % (theme, dst))


if __name__ == '__main__':
    main()
