import sys, re, xml.etree.ElementTree as ET
path, mode = sys.argv[1], sys.argv[2]
arg = sys.argv[3] if len(sys.argv) > 3 else ""
try:
    tree = ET.parse(path)
    root = tree.getroot()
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
        print("%s|%s|%s" % (t[:40].replace("|","/"), d[:30].replace("|","/"), center(n)))
elif mode == "press":
    # THE BUTTON, NOT THE SENTENCE THAT MENTIONS IT. A dialog's message says "This phone will make a
    # new key now" and its button says "MAKE A NEW KEY"; a substring search finds the message first and
    # taps the middle of a paragraph, which is exactly how a mint tap landed at 540 1204 on a dialog
    # whose button is at 770 1385. So: only clickable nodes, exact text first, then substring.
    arg_l = arg.strip().lower()
    cands = [n for n in nodes if n.get("clickable") == "true" and ((n.get("text") or "").strip() or (n.get("content-desc") or "").strip())]
    for n in cands:
        if (n.get("text") or "").strip().lower() == arg_l:
            print(center(n)); raise SystemExit(0)
    for n in cands:
        if arg_l in ((n.get("text") or "") + " " + (n.get("content-desc") or "")).lower():
            print(center(n)); raise SystemExit(0)
    print("0 0")
elif mode == "resid":
    # BY RESOURCE ID, because some taps have no words. The chat header's picture is the way into the
    # peer profile and it carries no text and no content description - only android:id. A proof that
    # guesses coordinates for it is a proof that silently taps the wallpaper on the next screen size.
    needle = arg.lower()
    for n in nodes:
        rid = (n.get("resource-id") or "").lower()
        if rid.endswith(needle) or needle in rid:
            print(center(n)); raise SystemExit(0)
    print("0 0")
elif mode == "mask":
    # NO CREDENTIALS IN A DUMP (Main, 28/12 19:00). A screen dump captured the sign-in form's Username
    # field and that dump went into a run artifact, and ph-build is a public repo. Every EditText value
    # is replaced here, in the dump itself, except the placeholder strings the gate's own helpers read
    # (composer, chat_open) - so masking cannot break the flow it protects.
    KEEP = {"type a message", "message composition", "device health message", "search",
            "display name (optional)", "username", "password", "recovery code", "email", "name"}
    changed = 0
    for n in nodes:
        if n.get("class") != "android.widget.EditText":
            continue
        t = (n.get("text") or "")
        if not t.strip() or t.strip().lower() in KEEP:
            continue
        n.set("text", "[masked]")
        changed += 1
    if changed:
        tree.write(path, encoding="utf-8", xml_declaration=True)
    print(changed)
elif mode == "filled":
    # THE LENGTH OF EACH EDITABLE FIELD, NEVER THE TEXT. A setup step that types a password and then
    # submits has to be able to say whether the typing landed at all; the length answers that, and a
    # length is safe in a public run log where the text is not.
    boxes = [n for n in nodes if n.get("class") == "android.widget.EditText"]
    if not boxes:
        print("none")
    else:
        print(" ".join("%d:%d" % (i, len((n.get("text") or ""))) for i, n in enumerate(boxes)))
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
