import struct
import sys
import zlib
import zipfile


def add_entries(src, dst, adds):
    """Copy all entries of src zip to dst, appending `adds` ({name: bytes}) as STORED."""
    zin = zipfile.ZipFile(src)
    srcf = open(src, 'rb')
    out = open(dst, 'wb')
    central = []

    for zi in zin.infolist():
        name = zi.filename
        srcf.seek(zi.header_offset)
        lh = srcf.read(30)
        (sig, ver, flag, ctype, mtime, mdate, crc, csize, usize,
         fnlen, xlen) = struct.unpack('<IHHHHHIIIHH', lh)
        nb = srcf.read(fnlen)
        srcf.read(xlen)
        srcf.seek(zi.header_offset + 30 + fnlen + xlen)
        cdata = srcf.read(zi.compress_size)
        off = out.tell()
        out.write(struct.pack('<IHHHHHIIIHH', 0x04034B50, 20, flag & ~0x0008,
                              ctype, mtime, mdate, zi.CRC, zi.compress_size,
                              zi.file_size, len(nb), 0))
        out.write(nb)
        out.write(cdata)
        central.append((name, ctype, mtime, mdate, zi.CRC, zi.compress_size,
                        zi.file_size, off, zi.external_attr, zi.internal_attr,
                        zi.create_system, flag & ~0x0008))

    for name, data in adds.items():
        crc = zlib.crc32(data) & 0xFFFFFFFF
        nb = name.encode()
        off = out.tell()
        out.write(struct.pack('<IHHHHHIIIHH', 0x04034B50, 20, 0, 0, 0, 0,
                              crc, len(data), len(data), len(nb), 0))
        out.write(nb)
        out.write(data)
        central.append((name, 0, 0, 0, crc, len(data), len(data), off,
                        0o600 << 16, 0, 3, 0))

    cd_off = out.tell()
    for (name, ctype, mtime, mdate, crc, csize, usize, off, ext, inter,
         csys, flags) in central:
        nb = name.encode()
        out.write(struct.pack('<IHHHHHHIIIHHHHHII', 0x02014B50, 20, 20,
                              flags, ctype, mtime, mdate, crc, csize, usize,
                              len(nb), 0, 0, 0, 0, ext, off))
        out.write(nb)
    cd_size = out.tell() - cd_off
    out.write(struct.pack('<IHHHHIIH', 0x06054B50, 0, 0,
                          len(central), len(central), cd_size, cd_off, 0))
    out.close()
    srcf.close()
    print('entries %d (added %d) -> %s' % (len(central), len(adds), dst))


if __name__ == '__main__':
    src, dst, dex = sys.argv[1], sys.argv[2], sys.argv[3]
    dex_name = sys.argv[4] if len(sys.argv) > 4 else 'classes3.dex'
    add_entries(src, dst, {dex_name: open(dex, 'rb').read()})
