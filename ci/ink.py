#!/usr/bin/env python3
"""Is the ink inside the bubble readable?

His rule (15:45, 15:49): in an outgoing bubble the words and the ticks are white - the body, the
caption, the voice-note label, and the time and the tick at 80%. A colour that does not belong there
comes out dark on the bubble's blue and he cannot read it.

This reads a screencap and answers with pixels: inside the rectangle a view actually occupies (taken
from the hierarchy dump), how many pixels are near-white, and how bright the brightest of them is.
White ink on a coloured bubble always leaves near-white pixels inside the text's own box; dark ink on
the same box leaves none.

  ink.py <png> <x1> <y1> <x2> <y2> [threshold]
      prints: <near-white pixels> <brightest luminance 0-255> <bubble-coloured pixels>
"""
import sys, zlib, struct

def read_png(path):
    data = open(path, "rb").read()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise SystemExit("not a PNG: %s" % path)
    pos, idat, w, h, ctype = 8, [], None, None, None
    while pos < len(data):
        (ln,) = struct.unpack(">I", data[pos:pos + 4])
        typ = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + ln]
        if typ == b"IHDR":
            w, h, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            if depth != 8 or interlace != 0 or ctype not in (0, 2, 4, 6):
                raise SystemExit("unsupported PNG")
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

path = sys.argv[1]
x1, y1, x2, y2 = (int(v) for v in sys.argv[2:6])
thr = int(sys.argv[6]) if len(sys.argv) > 6 else 200
w, h, ch, rows = read_png(path)
x1, x2 = max(0, x1), min(w, x2)
y1, y2 = max(0, y1), min(h, y2)
white = 0
brightest = 0
bubble = 0
for y in range(y1, y2):
    line = rows[y]
    for x in range(x1, x2):
        o = x * ch
        r = line[o]
        g = line[o + 1] if ch >= 3 else line[o]
        b = line[o + 2] if ch >= 3 else line[o]
        lum = (r * 299 + g * 587 + b * 114) // 1000
        if lum > brightest:
            brightest = lum
        if r >= thr and g >= thr and b >= thr:
            white += 1
        # the outgoing bubble's own blue: strong blue, low red
        if b > 150 and r < 120 and g < 140:
            bubble += 1
print("%d %d %d" % (white, brightest, bubble))
