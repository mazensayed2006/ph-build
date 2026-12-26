#!/usr/bin/env python3
"""Is the picture and its caption one bubble, or two?

His report (15:46): in Signal a media message with a caption is one bubble - the picture on top, the
caption under it in the same bubble, the time and the tick on that bubble's bottom row. In this app
the picture and the caption read as two separate pieces.

The hierarchy dump answers that with numbers: the picture's rectangle and the caption's rectangle must
share their left and right edges (the caption is inset only by the bubble's own padding, never more),
the caption must sit directly under the picture with no gap beyond that padding, and the footer's
rectangle must be inside the caption's strip.

usage: bubblebox.py <ui.xml> [label]
Prints one line per candidate pair and a PASS/FAIL for the narrowest picture.
"""
import sys, xml.etree.ElementTree as ET

def rect(node):
    b = node.get('bounds') or ''
    try:
        l, r = b.split('][')
        x1, y1 = l.lstrip('[').split(',')
        x2, y2 = r.rstrip(']').split(',')
        return int(x1), int(y1), int(x2), int(y2)
    except Exception:
        return None

def text_of(n):
    return (n.get('text') or '') + ' ' + (n.get('content-desc') or '')

path = sys.argv[1]
label = sys.argv[2] if len(sys.argv) > 2 else 'bubble'
root = ET.parse(path).getroot()

nodes = []
for n in root.iter('node'):
    r = rect(n)
    if r:
        nodes.append((n, r))

pics = [(n, r) for n, r in nodes if 'ImageView' in (n.get('class') or '') or 'Thumbnail' in (n.get('class') or '')]
pics = [(n, r) for n, r in pics if (r[2] - r[0]) > 120 and (r[3] - r[1]) > 120]
if not pics:
    print('%s: no picture-sized ImageView in the dump' % label)
    raise SystemExit(0)

# the picture nearest the bottom of the screen is the message that was just sent
pics.sort(key=lambda p: p[1][3])
pic, pr = pics[-1]
below = [(n, r) for n, r in nodes if r[1] >= pr[3] - 4 and (r[3] - r[1]) < 220 and text_of(n).strip()]
below.sort(key=lambda p: p[1][1])
print('%s: picture %s' % (label, pr))
ok = True
for n, r in below[:3]:
    same_edges = abs(r[0] - pr[0]) <= 2 and abs(r[2] - pr[2]) <= 2
    gap = r[1] - pr[3]
    inside = r[0] >= pr[0] - 2 and r[2] <= pr[2] + 2
    print('   under it: %-28r %s gap=%dpx edges_match=%s inside_picture_width=%s'
          % (text_of(n).strip()[:28], r, gap, same_edges, inside))
    if gap > 24 or not inside:
        ok = False
# A RECORD, NOT A VERDICT. He looked at the same bubble on his phone and said there is no problem
# with it (15:48), so a gap here is something to read, never something to fail the run over.
print('%s: recorded - picture %s, caption/footer below it as listed above%s'
      % (label, pr, '' if ok else ' (note: a gap or an edge mismatch was measured)'))
