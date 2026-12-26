#!/usr/bin/env python3
"""Look at the pixels, not at a log line.

The user's rule: a feature counts as working when you can see it working, and a log line saying it
worked does not count. For media that means the picture itself has to be on the screen of the phone
that did not send it. This reads a screencap PNG and counts the pixels of the colour the gate sent,
inside the message-list band only, so the answer is "the image is drawn" or "no pixel of it is there".

No third-party modules: PNG decode and encode are zlib plus the five row filters.

  pix.py count  <png> <x1> <y1> <x2> <y2> <r> <g> <b> <tol>      -> prints the count
  pix.py crop   <png> <x1> <y1> <x2> <y2> <out.png>              -> writes the band as its own PNG
"""
import sys, zlib, struct

def read_png(path):
    data = open(path, "rb").read()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise SystemExit("not a PNG: %s" % path)
    pos, idat, w = 8, [], None
    while pos < len(data):
        (ln,) = struct.unpack(">I", data[pos:pos + 4])
        typ = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + ln]
        if typ == b"IHDR":
            w, h, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            if depth != 8 or interlace != 0 or ctype not in (0, 2, 4, 6):
                raise SystemExit("unsupported PNG: depth=%d ctype=%d interlace=%d" % (depth, ctype, interlace))
        elif typ == b"IDAT":
            idat.append(body)
        elif typ == b"IEND":
            break
        pos += 12 + ln
    raw = zlib.decompress(b"".join(idat))
    ch = {0: 1, 2: 3, 4: 2, 6: 4}[ctype]
    stride = w * ch
    rows, prev, i = [], bytearray(stride), 0
    for _ in range(h):
        f = raw[i]; i += 1
        line = bytearray(raw[i:i + stride]); i += stride
        if f == 1:
            for x in range(ch, stride):
                line[x] = (line[x] + line[x - ch]) & 0xFF
        elif f == 2:
            for x in range(stride):
                line[x] = (line[x] + prev[x]) & 0xFF
        elif f == 3:
            for x in range(stride):
                a = line[x - ch] if x >= ch else 0
                line[x] = (line[x] + ((a + prev[x]) >> 1)) & 0xFF
        elif f == 4:
            for x in range(stride):
                a = line[x - ch] if x >= ch else 0
                b = prev[x]
                c = prev[x - ch] if x >= ch else 0
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[x] = (line[x] + pr) & 0xFF
        rows.append(bytes(line))
        prev = line
    return w, h, ch, rows

def write_png(path, w, h, rows):
    raw = b"".join(b"\x00" + r for r in rows)
    def chunk(t, b):
        return struct.pack(">I", len(b)) + t + b + struct.pack(">I", zlib.crc32(t + b) & 0xFFFFFFFF)
    open(path, "wb").write(
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(raw, 6))
        + chunk(b"IEND", b"")
    )

def main():
    mode = sys.argv[1]
    path = sys.argv[2]
    x1, y1, x2, y2 = (int(v) for v in sys.argv[3:7])
    w, h, ch, rows = read_png(path)
    x1, x2 = max(0, x1), min(w, x2)
    y1, y2 = max(0, y1), min(h, y2)
    if mode == "count":
        r, g, b, tol = (int(v) for v in sys.argv[7:11])
        n = 0
        for y in range(y1, y2):
            line = rows[y]
            for x in range(x1, x2):
                o = x * ch
                rr = line[o]
                gg = line[o + 1] if ch >= 3 else line[o]
                bb = line[o + 2] if ch >= 3 else line[o]
                if abs(rr - r) <= tol and abs(gg - g) <= tol and abs(bb - b) <= tol:
                    n += 1
        print(n)
    elif mode == "crop":
        out = []
        for y in range(y1, y2):
            line = rows[y]
            px = bytearray()
            for x in range(x1, x2):
                o = x * ch
                px += bytes((line[o], line[o + 1] if ch >= 3 else line[o], line[o + 2] if ch >= 3 else line[o]))
            out.append(bytes(px))
        write_png(sys.argv[7], x2 - x1, y2 - y1, out)
        print("%s %dx%d" % (sys.argv[7], x2 - x1, y2 - y1))
    else:
        raise SystemExit("mode is count or crop")

main()
