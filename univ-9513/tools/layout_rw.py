"""Read/rebuild GFrame type-3 layout payloads (flat node list format).

Payload layout (verified against libcmb_InstrumentPannelLargePackage.so):
  0x00 u32 0x518 magic
  0x04 u32 payload size
  0x08 u32 version (3)
  0x0C u32 0
  0x10 u32 0
  0x14 u32 stringAreaLen
  0x18 u32 stringCount (== node/class count)
  0x1C u32 offsets[count]  (relative to strings base = 0x1C + 4*count)
  base   : class names, NUL separated, 4-byte aligned
  after strings:
        [inline strings pool, only for some packages]  -- ignored here
        [u32 attrCount][u32 attrIds[attrCount]][u32 attrValues[attrCount]]
        [tail tokens ...]
"""
import struct


class Layout:
    def __init__(self, payload):
        self.data = bytearray(payload)
        magic, size, version = struct.unpack_from('<III', payload, 0)
        assert magic == 0x518 and version == 3, (hex(magic), version)
        self.string_area_len, self.count = struct.unpack_from('<II', payload, 0x14)
        arr = 0x1C
        self.base = arr + 4 * self.count
        self.classes = []
        for i in range(self.count):
            off = struct.unpack_from('<I', payload, arr + 4 * i)[0]
            pos = self.base + off
            end = payload.find(b'\0', pos)
            self.classes.append(payload[pos:end].decode('latin1'))
        # class-name area end == node data start (4-aligned)
        self.node_off = (self.base + self.string_area_len + 3) & ~3
        words = [struct.unpack_from('<I', payload, i)[0]
                 for i in range(self.node_off, len(payload) - 3, 4)]
        self.words = words
        # find first attr-id token (0x1080xxxx)
        first = None
        for i, w in enumerate(words):
            if (w >> 16) == 0x1080:
                first = i
                break
        assert first is not None, 'cannot locate attr table'
        self.header = words[:first]            # header words (last = attrCount)
        self.attr_count = words[first - 1]
        self.attr_ids = words[first:first + self.attr_count]
        self.attr_values = words[first + self.attr_count:first + 2 * self.attr_count]
        self.extra = words[first + 2 * self.attr_count:]   # tail tokens

    # ---------------------------------------------------------------- helpers
    def node_segments(self):
        """[(start,end)] indexes into attr_ids for each node (starts at id attr)."""
        starts = [i for i, a in enumerate(self.attr_ids) if a == 0x10800022]
        segs = []
        for k, s in enumerate(starts):
            e = starts[k + 1] if k + 1 < len(starts) else len(self.attr_ids)
            segs.append((s, e))
        return segs

    def header_words(self):
        return self.header

    # ------------------------------------------------------------------ build
    def build(self, classes, header, attr_ids, attr_values, extra):
        # class name table (NUL terminated, 4-byte aligned)
        names = bytearray()
        offsets = []
        for name in classes:
            offsets.append(len(names))
            names += name.encode('latin1') + b'\0'
        while len(names) % 4:
            names.append(0)
        string_area_len = len(names)
        base = 0x1C + 4 * len(classes)
        head = bytearray()
        head += struct.pack('<III', 0x518, 0, 3)      # size patched later
        head += struct.pack('<II', 0, 0)
        head += struct.pack('<II', string_area_len, len(classes))
        for o in offsets:
            head += struct.pack('<I', o)
        assert len(head) == base, (len(head), base)
        body = bytearray()
        for w in header:
            body += struct.pack('<I', w)
        for w in attr_ids:
            body += struct.pack('<I', w)
        for w in attr_values:
            body += struct.pack('<I', w)
        for w in extra:
            body += struct.pack('<I', w)
        out = bytes(head) + bytes(names) + bytes(body)
        struct.pack_into('<I', bytearray(out), 0, 0x518)
        out = bytearray(out)
        struct.pack_into('<I', out, 4, len(out))
        return bytes(out)

    def to_bytes(self):
        return self.build(self.classes, self.header, self.attr_ids,
                          self.attr_values, self.extra)


