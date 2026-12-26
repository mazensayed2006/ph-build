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
    # ONE PICTURE, ONE ROW. His report (15:14) is that the viewer's strip and the all-media grid show
    # the same picture over and over while the conversation shows it once. Two different faults look
    # identical on the screen: the same picture stored under several messages (a placeholder row and
    # the real row both kept), or one message carrying several attachment rows. This counts both, so
    # the verdict names the fault instead of guessing at it.
    try:
        cols = [r[1] for r in cur.execute("PRAGMA table_info(attachment)")]
        if "message_id" in cols:
            total = cur.execute("SELECT count(*) FROM attachment").fetchone()[0]
            withmsg = cur.execute("SELECT count(DISTINCT message_id) FROM attachment WHERE message_id IS NOT NULL").fetchone()[0]
            print("   attachment rows: %d, over %d distinct messages" % (total, withmsg))
            dupes = list(cur.execute(
                "SELECT message_id, count(*) AS n FROM attachment WHERE message_id IS NOT NULL "
                "GROUP BY message_id HAVING n > 1 ORDER BY n DESC LIMIT 10"))
            if dupes:
                print("   MESSAGES WITH MORE THAN ONE ATTACHMENT ROW: %d" % len(dupes))
                for mid, n in dupes:
                    try:
                        row = cur.execute("SELECT thread_id, date_sent, substr(coalesce(body,''),1,30) FROM message WHERE _id=?", (mid,)).fetchone()
                    except Exception:
                        row = None
                    print("      message %s: %s attachment rows%s" % (mid, n, (" (thread %s: %r)" % (row[0], row[2]) if row else "")))
            else:
                print("   MESSAGES WITH MORE THAN ONE ATTACHMENT ROW: none")
            # the same picture held under more than one message: compare the stored file identity
            key = next((c for c in ("unique_id", "data_hash", "remote_key") if c in cols), None)
            if key:
                same = list(cur.execute(
                    "SELECT %s, count(DISTINCT message_id) AS n, count(*) AS rows FROM attachment "
                    "WHERE %s IS NOT NULL AND message_id IS NOT NULL GROUP BY %s HAVING n > 1 ORDER BY rows DESC LIMIT 10" % (key, key, key)))
                if same:
                    print("   ONE FILE UNDER SEVERAL MESSAGES: %d" % len(same))
                    for uid, nmsg, rows in same:
                        print("      file %s: %s messages, %s rows" % (str(uid)[:40], nmsg, rows))
                else:
                    print("   ONE FILE UNDER SEVERAL MESSAGES: none")
    except Exception as e:
        print("   could not count attachment rows: %s" % e)
    con.close()
