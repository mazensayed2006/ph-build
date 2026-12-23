p = 'src/api.js'
s = open(p).read()


def rep(old, new, n=1):
    global s
    c = s.count(old)
    assert c == n, (c, n, old[:90])
    s = s.replace(old, new)


# a row that still carries a real name in the plaintext column is the one to show: that is a row
# written before this build, or a fixture. A migrated row has the HMAC there and the name sealed.
rep("""  const us = u || (looksHmac(row.username) ? '' : String(row.username || ''));
  const ds = d || (looksHmac(row.display_name) ? '' : String(row.display_name || ''));
  return {username: us, displayName: ds};""",
    """  const plainU = (row.username && !looksHmac(row.username)) ? String(row.username) : '';
  const plainD = (row.display_name && !looksHmac(row.display_name)) ? String(row.display_name) : '';
  return {username: plainU || u, displayName: plainD || d};""")

# the two lookups that still bound a name to the HMAC column
rep("""      peer = await db(env).prepare('SELECT id FROM users WHERE username = ?').bind(runame).first();""",
    """      const runameH = await nameHmac(env, runame);
      peer = await db(env).prepare('SELECT id FROM users WHERE username = ? OR username_hmac = ?').bind(runameH, runameH).first();""")
rep("""    const row = await db(env).prepare('SELECT id, salt, hash, hash_v FROM users WHERE username = ?').bind(uname).first();""",
    """    const unameH2 = await nameHmac(env, uname);
    const row = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, salt, hash, hash_v FROM users WHERE username = ? OR username_hmac = ?').bind(unameH2, unameH2).first();""")

open(p, 'w').write(s)
print('part 7 ok')
