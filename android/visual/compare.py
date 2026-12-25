#!/usr/bin/env python3
"""Compare two screenshot runs made by visual.sh.

  compare.py --current RUN_DIR --previous RUN_DIR [--out REPORT_DIR] [--threshold 0.1]

Reads index.json in each run, matches images by file name, and writes
report.json + report.html plus, for every image that moved, a diff image and a
side-by-side image. Exit code 0 = nothing moved, 1 = something moved,
2 = a screen appeared or disappeared.
"""
import argparse
import json
import os
import sys


def load_index(d):
    p = os.path.join(d, "index.json")
    if os.path.exists(p):
        with open(p, encoding="utf-8") as f:
            return {e["file"]: e for e in json.load(f)}
    return {n: {"file": n} for n in os.listdir(d) if n.endswith(".png")}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--current", required=True)
    ap.add_argument("--previous", required=True)
    ap.add_argument("--out", default=None)
    ap.add_argument("--threshold", type=float, default=0.0,
                    help="percent of pixels that may differ before a screen counts as changed")
    a = ap.parse_args()
    out = a.out or os.path.join(a.current, "diff-vs-" + os.path.basename(a.previous.rstrip("/")))
    os.makedirs(out, exist_ok=True)
    cur, prev = load_index(a.current), load_index(a.previous)

    try:
        from PIL import Image, ImageChops
    except ImportError:
        Image = None

    rows, moved, appeared = [], 0, 0
    for name in sorted(set(cur) | set(prev)):
        row = {"file": name, "status": "", "changed_percent": None,
               "diff_image": None, "side_by_side": None}
        if name not in prev:
            row["status"] = "new"
            appeared += 1
        elif name not in cur:
            row["status"] = "missing"
            appeared += 1
        else:
            cp, pp = os.path.join(a.current, name), os.path.join(a.previous, name)
            if Image is None:
                same = open(cp, "rb").read() == open(pp, "rb").read()
                row["status"] = "identical" if same else "changed"
                if not same:
                    moved += 1
            else:
                im_c = Image.open(cp).convert("RGB")
                im_p = Image.open(pp).convert("RGB")
                if im_c.size != im_p.size:
                    im_p = im_p.resize(im_c.size)
                diff = ImageChops.difference(im_c, im_p)
                bbox = diff.getbbox()
                changed = 0.0
                if bbox is not None:
                    hist = diff.convert("L").histogram()
                    changed = 100.0 * sum(hist[8:]) / float(im_c.size[0] * im_c.size[1])
                if changed > a.threshold:
                    row["status"] = "changed"
                    row["changed_percent"] = round(changed, 3)
                    moved += 1
                    mask = diff.convert("L").point(lambda v: 255 if v > 8 else 0)
                    red = Image.new("RGB", im_c.size, (255, 0, 0))
                    overlay = im_c.copy()
                    overlay.paste(red, (0, 0), mask)
                    dpath = os.path.join(out, "diff-" + name)
                    overlay.save(dpath)
                    side = Image.new("RGB", (im_c.size[0] * 2 + 8, im_c.size[1]), (30, 30, 30))
                    side.paste(im_p, (0, 0))
                    side.paste(im_c, (im_c.size[0] + 8, 0))
                    spath = os.path.join(out, "sbs-" + name)
                    side.save(spath)
                    row["diff_image"] = os.path.relpath(dpath, out)
                    row["side_by_side"] = os.path.relpath(spath, out)
                else:
                    row["status"] = "identical"
                    row["changed_percent"] = round(changed, 3)
        rows.append(row)

    with open(os.path.join(out, "report.json"), "w", encoding="utf-8") as f:
        json.dump({"current": a.current, "previous": a.previous, "rows": rows}, f, indent=2)

    html = ["<!doctype html><meta charset='utf-8'><title>visual diff</title>",
            "<style>body{background:#111;color:#eee;font:14px system-ui;margin:24px}",
            "td,th{padding:6px 10px;border-bottom:1px solid #333;text-align:left}",
            ".changed{color:#ffb020}.identical{color:#5ac37a}.new,.missing{color:#5aa9ff}",
            "img{max-width:46vw;border:1px solid #333}</style>",
            "<h1>Visual diff</h1><p>current: %s<br>previous: %s</p>" % (a.current, a.previous),
            "<table><tr><th>screen</th><th>status</th><th>moved %</th>"
            "<th>previous / current</th></tr>"]
    for r in rows:
        img = ("<a href='%s'><img src='%s'></a>" % (r["side_by_side"], r["side_by_side"])) \
            if r["side_by_side"] else ""
        pct = "" if r["changed_percent"] is None else ("%.2f%%" % r["changed_percent"])
        html.append("<tr><td>%s</td><td class='%s'>%s</td><td>%s</td><td>%s</td></tr>"
                    % (r["file"], r["status"], r["status"], pct, img))
    html.append("</table>")
    with open(os.path.join(out, "report.html"), "w", encoding="utf-8") as f:
        f.write("\n".join(html))

    width = max(len(r["file"]) for r in rows) if rows else 10
    for r in rows:
        pct = "" if r["changed_percent"] is None else " %6.2f%%" % r["changed_percent"]
        print("%-*s  %-9s%s" % (width, r["file"], r["status"], pct))
    print("\n%d changed, %d new/missing, %d total" % (moved, appeared, len(rows)))
    print("report: " + os.path.join(out, "report.html"))
    return 0 if (moved == 0 and appeared == 0) else (2 if appeared else 1)


if __name__ == "__main__":
    sys.exit(main())
