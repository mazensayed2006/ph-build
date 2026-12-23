p = 'src/api.js'
s = open(p).read()


def rep(old, new, n=1):
    global s
    c = s.count(old)
    assert c == n, (c, n, old[:90])
    s = s.replace(old, new)


# the admin lists keep their four fields: withNames adds display_name, not a second name field
rep("""    row.username = nm.username;
    row.display_name = nm.displayName;
    row.displayName = nm.displayName;""",
    """    row.username = nm.username;
    row.display_name = nm.displayName;""")

# the owner's name, as a screen shows it
rep("""/* the pinned owner is an HMAC; a row may still hold the name itself""",
    """/* the owner's name as a screen shows it: the pinned HMAC opened back to the name */
async function ownerDisplay(env){
  const h = await ownerName(env);
  if(!h) return null;
  try {
    const r = await db(env).prepare('SELECT username, username_enc, display_name, display_enc FROM users WHERE username = ? OR username_hmac = ?').bind(h, h).first();
    const nm = await openedNames(env, r || {});
    if(nm.username) return nm.username;
  } catch(e){}
  return null;
}
/* the pinned owner is an HMAC; a row may still hold the name itself""")

# the three admin answers name the owner
rep("""    return j({owner: await ownerName(env), users: rows.results || []});""",
    """    return j({owner: await ownerDisplay(env), users: rows.results || []});""", 2)
rep("""      owner: await ownerName(env),""",
    """      owner: await ownerDisplay(env),""")

# the invite names the inviter
rep("""    const owner = await db(env).prepare('SELECT id, username, peer_id FROM users WHERE id = ?').bind(ownerId).first();""",
    """    const owner = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, peer_id FROM users WHERE id = ?').bind(ownerId).first();""")
rep("""    return j({ok: true, peer: {id: ownerId, username: owner.username}, pairedAt: at});""",
    """    return j({ok: true, peer: {id: ownerId, username: (await openedNames(env, owner)).username}, pairedAt: at});""")

open(p, 'w').write(s)
print('part 6 ok')
