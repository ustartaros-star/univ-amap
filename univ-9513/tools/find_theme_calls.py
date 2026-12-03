"""Find call sites (in libInstrumentPannelLarge.so) of selected libCommon APIs via PLT mapping."""
import os
import re
import struct
import subprocess
import sys

WS = r'C:\Deepseek\Nav9.5.0013'
OD = r'C:\Android\Sdk\ndk\28.2.13676358\toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-objdump.exe'
LIB = os.path.join(WS, 'univ-9513', 'apk', 'lib', 'arm64-v8a',
                   'libInstrumentPannelLarge.so')
DUMP = os.path.join(WS, 'univ-9513', 'work', 'ipl_dump.txt')

TARGETS = ['GetCurrentScreenTheme', 'GetCurrentScreenScreenProjectionSize',
           'GetScreenMode', 'IsIaccTheme', 'GetCurrentScreenMode',
           'SetCurrentScreenTheme', 'SetCurrentScreenMode']


def load_sections(data):
    e_shoff = struct.unpack_from('<Q', data, 0x28)[0]
    e_shentsize = struct.unpack_from('<H', data, 0x3A)[0]
    e_shnum = struct.unpack_from('<H', data, 0x3C)[0]
    e_shstrndx = struct.unpack_from('<H', data, 0x3E)[0]
    shstr_off = struct.unpack_from('<Q', data, e_shoff + e_shstrndx * e_shentsize + 0x18)[0]

    def sname(off):
        end = data.index(b'\0', shstr_off + off)
        return data[shstr_off + off:end].decode('latin1')
    # BUG guard: shstr_off is the virtual addr mapped 1:1 for this file
    secs = {}
    for i in range(e_shnum):
        o = e_shoff + i * e_shentsize
        name_off = struct.unpack_from('<I', data, o)[0]
        secs[sname(name_off)] = dict(
            addr=struct.unpack_from('<Q', data, o + 0x10)[0],
            off=struct.unpack_from('<Q', data, o + 0x18)[0],
            size=struct.unpack_from('<Q', data, o + 0x20)[0],
            link=struct.unpack_from('<I', data, o + 0x28)[0],
            info=struct.unpack_from('<I', data, o + 0x2C)[0],
            entsize=struct.unpack_from('<Q', data, o + 0x38)[0],
        )
    return secs


def cstr(data, off):
    end = data.index(b'\0', off)
    return data[off:end].decode('latin1')


def main():
    data = open(LIB, 'rb').read()
    secs = load_sections(data)
    plt = secs['.plt']
    rela = secs['.rela.plt']
    dynsym = secs['.dynsym']
    dynstr = secs['.dynstr']
    n = rela['size'] // rela['entsize']
    plt_addr = {}
    for i in range(n):
        o = rela['off'] + i * rela['entsize']
        r_info = struct.unpack_from('<Q', data, o + 8)[0]
        sym = r_info >> 32
        so = dynsym['off'] + sym * 24
        st_name = struct.unpack_from('<I', data, so)[0]
        name = cstr(data, dynstr['off'] + st_name)
        stub = plt['addr'] + 32 + i * 16
        plt_addr[name] = stub

    if not os.path.exists(DUMP):
        print('disassembling...')
        with open(DUMP, 'w', encoding='utf-8', errors='replace') as f:
            subprocess.run([OD, '-d', LIB], stdout=f, stderr=subprocess.DEVNULL)

    lines = open(DUMP, encoding='utf-8', errors='replace').read().split('\n')
    for t in TARGETS:
        matches = [k for k in plt_addr if t in k]
        if not matches:
            print('-- no plt for', t)
            continue
        for name in matches:
            stub = plt_addr[name]
            pat = re.compile(r'bl\s+0x%x\b' % stub)
            hits = [i for i, l in enumerate(lines) if pat.search(l)]
            print('== %s  plt=0x%x  callers=%d' % (name, stub, len(hits)))
            for i in hits[:12]:
                print('  ---- context @', lines[i].split(':')[0].strip())
                for j in range(max(0, i - 6), min(len(lines), i + 3)):
                    print('   ', lines[j][:150])


if __name__ == '__main__':
    main()


