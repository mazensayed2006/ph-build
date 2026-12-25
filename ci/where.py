import sys, re, xml.etree.ElementTree as ET
path, mode, arg = sys.argv[1], sys.argv[2], sys.argv[3]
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
if mode == "class":
    cls, idx = arg.split("#")
    hits = [n for n in nodes if n.get("class") == cls]
    print(center(hits[int(idx)]) if len(hits) > int(idx) else "0 0")
else:
    for n in nodes:
        if (n.get("text") or "").strip() == arg:
            print(center(n)); raise SystemExit(0)
    print("0 0")
