import sys, re, xml.etree.ElementTree as ET
path, mode = sys.argv[1], sys.argv[2]
arg = sys.argv[3] if len(sys.argv) > 3 else ""
try:
    root = ET.parse(path).getroot()
except Exception:
    print("0 0"); raise SystemExit(0)
nodes = list(root.iter("node"))
def center(n):
    m = re.findall(r"-?\d+", n.get("bounds", "[0,0][0,0]"))
    if len(m) != 4: return "0 0"
    x1, y1, x2, y2 = map(int, m)
    return "%d %d" % ((x1 + x2) // 2, (y1 + y2) // 2)
if mode == "texts":
    for n in nodes:
        t = (n.get("text") or "").strip(); d = (n.get("content-desc") or "").strip()
        if t or d:
            print("%s | %s | %s | %s" % (n.get("class"), t[:60], d[:30], n.get("bounds")))
elif mode == "class":
    cls, idx = arg.split("#")
    hits = [n for n in nodes if n.get("class") == cls]
    print(center(hits[int(idx)]) if len(hits) > int(idx) else "0 0")
elif mode == "buttons":
    for n in nodes:
        if n.get("clickable") != "true": continue
        t = (n.get("text") or "").strip(); d = (n.get("content-desc") or "").strip()
        if not t and not d: continue
        print("%s|%s|%s|%s" % (n.get("class",""), t[:40].replace("|","/"), d[:30].replace("|","/"), center(n)))
elif mode == "exact":
    # THE LABEL ITSELF, NOT A SUBSTRING. `find` lowercases and matches inside a sentence, so "make a new
    # key" matched the dialog's body ("This phone will make a new key now") before the button; the
    # old `exact()` helper passed its label as argv[2], which made it the MODE, so arg stayed "" and it
    # returned the centre of the first node with no text at all. Both are fixed here.
    needle = arg.strip().lower()
    for n in nodes:
        t = (n.get("text") or "").strip(); d = (n.get("content-desc") or "").strip()
        if t.lower() == needle or d.lower() == needle:
            print(center(n)); raise SystemExit(0)
    print("0 0")
elif mode == "header":
    # THE CONVERSATION HEADER, NOT A GUESSED COORDINATE: the widest clickable node in the band above
    # the message list, skipping the back arrow and the overflow control. Prints "x y label".
    best = None
    for n in nodes:
        if n.get("clickable") != "true": continue
        m = re.findall(r"-?\d+", n.get("bounds", "[0,0][0,0]"))
        if len(m) != 4: continue
        x1, y1, x2, y2 = map(int, m)
        cy = (y1 + y2) // 2
        t = (n.get("text") or "").strip(); d = (n.get("content-desc") or "").strip()
        low = (t + " " + d).lower()
        if cy < 110 or cy > 380: continue
        if any(k in low for k in ("back", "navigate up", "more", "menu", "search")): continue
        w = x2 - x1
        if best is None or w > best[0]: best = (w, (x1 + x2) // 2, cy, (t or d)[:24])
    print("%d %d %s" % (best[1], best[2], best[3]) if best else "0 0")
elif mode == "imgrows":
    # THE MESSAGE LIST'S OWN PICTURES, BY POSITION. The chat header's avatar is a node with the
    # content-desc "Contact Photo Image" and the composer carries a camera button, so a check that
    # matches the word "photo" anywhere on the screen passes on chrome - which is exactly how run
    # 51913183728 reported a photo that was never sent. This counts only image nodes that sit in the
    # list band (between the header and the composer) and are at least thumbnail-sized.
    media = ("photo", "image", "video", "picture", "media", "gif", "sticker", "voice note", "thumbnail")
    n = 0
    for node in nodes:
        m = re.findall(r"-?\d+", node.get("bounds", "[0,0][0,0]"))
        if len(m) != 4: continue
        x1, y1, x2, y2 = map(int, m)
        cy = (y1 + y2) // 2
        # the header band and the composer band are chrome: the avatar, the back arrow, the camera
        # and mic buttons all live there, and matching them is how the false pass happened
        if cy < 380 or cy > 1330: continue
        w, h = x2 - x1, y2 - y1
        cls = (node.get("class") or "").lower()
        d = (node.get("content-desc") or "").lower()
        t = (node.get("text") or "").lower()
        big = w >= 180 and h >= 150
        # a picture row is either a large image node, or any node in the list that names itself as
        # media - a bubble described "Photo" counts even when the drawing view is not an ImageView
        if big and ("imageview" in cls or "textureview" in cls or "surfaceview" in cls):
            n += 1
        elif any(k in d or k in t for k in media):
            n += 1
    print(n)
elif mode == "duration":
    # THE VIDEO'S OWN BADGE. The picker draws the length on a video cell ("0:02"); a photo cell has
    # none, so this is what tells the two apart in a grid that holds both.
    for n in nodes:
        t = (n.get("text") or "").strip()
        if re.fullmatch(r"\d{1,2}:\d{2}(:\d{2})?", t):
            print(center(n)); raise SystemExit(0)
    print("0 0")
elif mode == "find":
    needle = arg.lower()
    for n in nodes:
        t = (n.get("text") or "").strip(); d = (n.get("content-desc") or "").strip()
        if needle in t.lower() or needle in d.lower():
            print(center(n)); raise SystemExit(0)
    print("0 0")
else:
    for n in nodes:
        if (n.get("text") or "").strip() == arg:
            print(center(n)); raise SystemExit(0)
    print("0 0")
