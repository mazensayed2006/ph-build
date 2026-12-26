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
    # WHICH CONVERSATION, AND WHICH ROWS ARE IN IT. The question "the row is written but the thread
    # shows nothing" splits into "the row belongs to another conversation" and "the row belongs here
    # and is drawn as nothing", and only the thread table answers the first. So threads and
    # recipients are printed too, with every thread's message count.
    for t in tables:
        low = t.lower()
        if low in ("thread", "recipient"):
            try:
                cols = [r[1] for r in cur.execute("PRAGMA table_info(%s)" % t)]
                print("   table %s: %s" % (t, ", ".join(cols)))
                for row in list(cur.execute("SELECT * FROM %s LIMIT 12" % t)):
                    pairs = []
                    for c, v in zip(cols, row):
                        if v is None:
                            continue
                        if isinstance(v, bytes):
                            v = "<%d bytes>" % len(v)
                        s2 = str(v)
                        pairs.append("%s=%s" % (c, s2[:40]))
                    print("      " + "  ".join(pairs))
            except Exception as e:
                print("      could not read %s: %s" % (t, e))
            continue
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
    # how many messages each thread holds, newest thread first: two conversations with the same peer
    # look identical on the screen and only this count tells them apart
    try:
        cols = [r[1] for r in cur.execute("PRAGMA table_info(message)")]
        if "thread_id" in cols:
            print("   messages per thread:")
            for tid, n in list(cur.execute("SELECT thread_id, count(*) FROM message GROUP BY thread_id ORDER BY max(date_sent) DESC LIMIT 8")):
                print("      thread %s: %s messages" % (tid, n))
    except Exception as e:
        print("   could not count messages per thread: %s" % e)
    con.close()
