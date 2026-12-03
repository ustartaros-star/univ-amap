"""Patch a single file entry inside a (potentially huge) APK without recompressing everything.

Usage:
  python patch_apk.py <src.apk> <dst.apk> <entry-name> <new-file-path>

The APK signing block (if present) is dropped; the result is only meant for
in-place testing on a rooted emulator (Android <=9 does not re-verify the
signature of an installed APK at runtime).
"""
import struct
import sys
import zlib


def patch(src, dst, entry, newdata):
    with open(src, 'rb') as f:
        data = f.read()
    eocd = data.rfind(b'PK\x05\x06')
    if eocd < 0:
        raise SystemExit('no EOCD')
    (esig, disk, cd_disk, n_cd_disk, n_cd, cd_size, cd_off, clen) = struct.unpack('<IHHHHIIH', data[eocd:eocd + 22])
    cd = data[cd_off:cd_off + cd_size]
    out = bytearray()
    new_cd = bytearray()
    pos = 0
    hit = 0
    for _ in range(n_cd):
        if cd[pos:pos + 4] != b'PK\x01\x02':
            raise SystemExit('bad CD sig at %d' % pos)
        (sig, ver_made, ver_need, flags, method, mtime, mdate, crc, csize, usize,
         nlen, elen, clen2, diskno, iattr, eattr, lho) = struct.unpack('<IHHHHHHIIIHHHHHII', cd[pos:pos + 46])
        fname = cd[pos + 46:pos + 46 + nlen]
        extra = cd[pos + 46 + nlen:pos + 46 + nlen + elen]
        comm = cd[pos + 46 + nlen + elen:pos + 46 + nlen + elen + clen2]
        if data[lho:lho + 4] != b'PK\x03\x04':
            raise SystemExit('bad local sig for %r' % fname)
        (lsig, lver, lflags, lmethod, ltime, ldate, lcrc, lcsize, lusize,
         lnlen, lelen) = struct.unpack('<IHHHHHIIIHH', data[lho:lho + 30])
        lfname = data[lho + 30:lho + 30 + lnlen]
        lextra = data[lho + 30 + lnlen:lho + 30 + lnlen + lelen]
        dstart = lho + 30 + lnlen + lelen
        raw = data[dstart:dstart + lcsize]
        newlho = len(out)
        is_target = (fname.decode('utf-8', 'replace') == entry)
        if is_target:
            co = zlib.compressobj(9, zlib.DEFLATED, -15)
            cdata = co.compress(newdata) + co.flush()
            crc = zlib.crc32(newdata) & 0xffffffff
            method = 8
            flags = lflags & ~0x0008
            newlh = struct.pack('<IHHHHHIIIHH', 0x04034b50, lver, flags, method,
                                ltime, ldate, crc, len(cdata), len(newdata), lnlen, lelen) + lfname + lextra
            out += newlh + cdata
            csize, usize = len(cdata), len(newdata)
            hit += 1
        else:
            out += data[lho:lho + 30] + lfname + lextra + raw
            csize, usize, crc = lcsize, lusize, lcrc
            method = lmethod
            flags = lflags
        new_cd += struct.pack('<IHHHHHHIIIHHHHHII', 0x02014b50, ver_made, ver_need, flags, method,
                              mtime, mdate, crc, csize, usize, nlen, elen, clen2, diskno, iattr, eattr,
                              newlho) + fname + extra + comm
        pos += 46 + nlen + elen + clen2
    if hit != 1:
        raise SystemExit('entry matched %d times' % hit)
    cd_off2 = len(out)
    out += new_cd
    out += struct.pack('<IHHHHIIH', 0x06054b50, 0, 0, n_cd, n_cd, len(new_cd), cd_off2, 0)
    with open(dst, 'wb') as f:
        f.write(out)
    print('patched %s -> %s (%d bytes, entry %s new-size %d)' % (src, dst, len(out), entry, len(newdata)))


if __name__ == '__main__':
    src, dst, entry, newfile = sys.argv[1:5]
    with open(newfile, 'rb') as f:
        patch(src, dst, entry, f.read())
