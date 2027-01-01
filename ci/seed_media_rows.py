#!/usr/bin/env python3
"""Write one conversation with one picture into the app's own store, so the media page has real rows.

WHY NOT THE UI: a CI account is a throwaway with no peer, so there is no conversation to open and no
composer to attach from (`ci/media-overview.sh` stops at `SEED=failed:no-attach-control`). This writes
the four rows the app would have written and nothing else - it is the store's own schema, filled.

It reads the schema it finds instead of assuming it: every NOT NULL column without a default gets a
value of its declared type, and the columns this seed cares about are set explicitly. The last thing it
does is run the media page's own conditions over what it wrote and print how many rows they keep, so
the log carries a number and not an opinion.

usage: seed_media_rows.py <db-dir> <package> <local-png>
exit 0 = rows written (prints rows_visible=<n>); 1 = nothing written, with the reason.
"""
import glob
import os
import sqlite3
import sys
import time


def table_info(cur, table):
    return [(r[1], (r[2] or '').upper(), r[3], r[4]) for r in cur.execute('PRAGMA table_info(%s)' % table)]


def filler(columns, explicit):
    """Every NOT NULL column without a default that we are not setting gets a value of its type."""
    out = {}
    for name, kind, notnull, default in columns:
        if name in explicit or not notnull or default is not None:
            continue
        if 'INT' in kind:
            out[name] = 0
        elif 'REAL' in kind or 'FLOA' in kind or 'DOUB' in kind:
            out[name] = 0.0
        elif 'BLOB' in kind:
            out[name] = b''
        else:
            out[name] = ''
    return out


def insert(cur, table, explicit):
    values = dict(explicit)
    values.update(filler(table_info(cur, table), explicit))
    names = ', '.join('"%s"' % k for k in values)
    marks = ', '.join('?' for _ in values)
    cur.execute('INSERT INTO "%s" (%s) VALUES (%s)' % (table, names, marks), list(values.values()))
    return cur.lastrowid


def main():
    dbdir, pkg = sys.argv[1], sys.argv[2]
    local_png = sys.argv[3] if len(sys.argv) > 3 else ''

    candidates = sorted(glob.glob(os.path.join(dbdir, '**', '*.db'), recursive=True))
    db = None
    for path in candidates:
        try:
            con = sqlite3.connect(path)
            names = {r[0] for r in con.execute("SELECT name FROM sqlite_master WHERE type='table'")}
            con.close()
        except Exception:
            continue
        if {'message', 'attachment', 'thread', 'recipient'} <= names:
            db = path
            break
    if db is None:
        print('no database with message/attachment/thread/recipient was pulled (%d files)' % len(candidates))
        return 1
    print('database: %s (%d bytes)' % (os.path.basename(db), os.path.getsize(db)))

    con = sqlite3.connect(db)
    cur = con.cursor()
    now = int(time.time() * 1000)

    # WHO. A peer of its own, so this seed never touches a real conversation that may be in the store.
    peer = insert(cur, 'recipient', {'uuid': 'seed-media-peer', 'profile_given_name': 'seed'})
    thread = insert(cur, 'thread', {'recipient_id': peer, 'date': now, 'snippet': 'seed picture'})

    # WHAT. One incoming picture: the media page's conditions want a from_recipient, a thread with a
    # recipient, no story, no schedule, no view-once and no revision - the defaults of a plain row.
    message = insert(cur, 'message', {
        'thread_id': thread,
        'from_recipient_id': peer,
        'to_recipient_id': peer,
        'date_sent': now,
        'date_received': now,
        'date_server': now,
        'body': 'seed picture',
        'read': 1,
        'type': 20,          # BASE_INBOX_TYPE: an incoming message, which is what this row is
        'scheduled_date': -1,
        'view_once': 0,
        'story_type': 0,
    })
    picture = '/data/data/%s/files/media-seed/seed.png' % pkg
    insert(cur, 'attachment', {
        'message_id': message,
        'content_type': 'image/png',
        'data_file': picture,
        'data_size': os.path.getsize(local_png) if local_png and os.path.exists(local_png) else 0,
        'transfer_state': 0,  # DONE: the file is here, which is the state the bubble draws
        'quote': 0,
        'width': 240,
        'height': 240,
        'unique_id': int(now / 1000),
    })
    con.commit()

    # THE NUMBER, FROM THE PAGE'S OWN CONDITIONS. If this is zero the page will be empty and the
    # reason is in these columns, not in the screen.
    rows = cur.execute(
        "SELECT COUNT(*) FROM attachment a JOIN message m ON a.message_id = m._id"
        " JOIN thread t ON t._id = m.thread_id"
        " WHERE m.thread_id = ? AND m.scheduled_date < 0 AND m.view_once = 0 AND m.story_type = 0"
        "   AND m.latest_revision_id IS NULL AND a.quote = 0 AND a.sticker_pack_id IS NULL"
        "   AND m.from_recipient_id > 0 AND t.recipient_id > 0",
        (thread,)).fetchone()[0]
    total = cur.execute('SELECT COUNT(*) FROM attachment').fetchone()[0]
    print('thread=%d message=%d attachment_rows=%d rows_visible=%d' % (thread, message, total, rows))
    con.close()
    return 0 if rows > 0 else 1


if __name__ == '__main__':
    sys.exit(main())
