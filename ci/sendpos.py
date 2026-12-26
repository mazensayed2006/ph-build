import sys, re, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    print("0 0"); raise SystemExit(0)
field = None
for n in root.iter("node"):
    if (n.get("text") or "").strip().lower() in ("add a message", "device health message"):
        field = n; break
if field is None:
    print("0 0"); raise SystemExit(0)
m = re.findall(r"-?\d+", field.get("bounds", "[0,0][0,0]"))
if len(m) != 4:
    print("0 0"); raise SystemExit(0)
x1, y1, x2, y2 = map(int, m)
mid = (y1 + y2) // 2
best = None
for n in root.iter("node"):
    if n.get("clickable") != "true":
        continue
    b = re.findall(r"-?\d+", n.get("bounds", "[0,0][0,0]"))
    if len(b) != 4:
        continue
    bx1, by1, bx2, by2 = map(int, b)
    if bx1 >= x2 - 40 and abs(((by1 + by2) // 2) - mid) < 140:
        best = ((bx1 + bx2) // 2, (by1 + by2) // 2)
        break
print("%d %d" % best if best else "0 0")
