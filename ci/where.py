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
