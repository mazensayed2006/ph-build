#!/usr/bin/env python3
"""Print the message and attachment rows a phone actually holds, columns and all.

The app's own diag says what it thinks it did; this reads the database it wrote. Two phones' worth of
this is the difference between "the attachment row exists" and "the attachment row exists with the
columns the bubble reads".

usage: dbrows.py <dir> <prefix> <label>
Every *.db in <dir> whose name starts with <prefix> is opened read-only. For each, the tables that
look like messages or attachments are listed with their columns, then the newest rows are printed.
"""
import os, sqlite3, sys, glob

d, prefix, label = sys.argv[1], sys.argv[2], sys.argv[3]
files = sorted(glob.glob(os.path.join(d, prefix + "-*.db")) + glob.glob(os.path.join(d, prefix + "*.sqlite")))
print("===== %s: the database the phone holds =====" % label)
if not files:
    print("  (no database was pulled - the read did not reach the file)")
    raise SystemExit(0)

for path in files:
    print("-- %s (%d bytes)" % (os.path.basename(path), os.path.getsize(path)))
    try:
        con = sqlite3.connect("file:%s?mode=ro" % path, uri=True)
    except Exception as e:
        print("   could not open: %s" % e)
        continue
    cur = con.cursor()
    try:
        tables = [r[0] for r in cur.execute("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name")]
    except Exception as e:
        print("   could not list tables: %s" % e)
        continue
    for t in tables:
        low = t.lower()
        if not ("message" in low or "attach" in low or "part" in low):
            continue
        try:
            cols = [r[1] for r in cur.execute("PRAGMA table_info(%s)" % t)]
        except Exception:
            continue
        print("   table %s: %s" % (t, ", ".join(cols)))
        # the newest rows, newest first; the column names are the schema's own
        order = "date_sent" if "date_sent" in cols else ("date_received" if "date_received" in cols else None)
        q = "SELECT * FROM %s%s LIMIT 4" % (t, (" ORDER BY %s DESC" % order) if order else "")
        try:
            rows = list(cur.execute(q))
        except Exception as e:
            print("      could not read: %s" % e)
            continue
        for row in rows:
            pairs = []
            for c, v in zip(cols, row):
                if v is None:
                    continue
                if isinstance(v, bytes):
                    v = "<%d bytes>" % len(v)
                s = str(v)
                if len(s) > 60:
                    s = s[:57] + "..."
                pairs.append("%s=%s" % (c, s))
            print("      " + "  ".join(pairs))
    con.close()
