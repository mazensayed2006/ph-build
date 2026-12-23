p = 'src/api.js'
s = open(p).read()


def rep(old, new, n=1):
    global s
    c = s.count(old)
    assert c == n, (c, n, old[:100])
    s = s.replace(old, new)


# ---------- the admin key list ----------
rep("""    for(const u of (rows.results || [])){
      let has = false;
      try { has = !!(await mStoreGet(env, 'idk/' + u.id)); } catch(e){}
      out.push({id: u.id, username: u.username, key: has});
    }""",
    """    for(const u of (rows.results || [])){
      let has = false;
      try { has = !!(await mStoreGet(env, 'idk/' + u.id)); } catch(e){}
      const nm = await openedNames(env, u);
      out.push({id: u.id, username: nm.username, key: has});
    }""")
rep("""    const rows = await db(env).prepare('SELECT id, username FROM users ORDER BY id').all();
    const out = [];""",
    """    const rows = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc FROM users ORDER BY id').all();
    const out = [];""")

# ---------- the cleanup by name: the list is of names, the column holds HMACs ----------
rep("""    const appRows = await rowsOf(appStore, 'SELECT id, username, peer_id FROM users WHERE username IN (' + marks(CLEANUP_USERNAMES.length) + ')', CLEANUP_USERNAMES);""",
    """    const cleanupHmacs = [];
    for(const n of CLEANUP_USERNAMES) cleanupHmacs.push(await nameHmac(env, n));
    const appRows = await rowsOf(appStore, 'SELECT id, username, peer_id FROM users WHERE username IN (' + marks(cleanupHmacs.length) + ')', cleanupHmacs);""")

# ---------- the dashboard's rename of the other account ----------
rep("""        const wasPeer = String(peer.username || '').toLowerCase();
        await db(env).prepare('UPDATE users SET username = ? WHERE id = ?').bind(nu, peer.id).run();
        if(wasPeer && wasPeer !== nu) await reserveUsername(env, wasPeer, peer.id);""",
    """        const wasPeer = String(peer.username || '').toLowerCase();
        const nhPeer = await nameHmac(env, nu);
        await db(env).prepare('UPDATE users SET username = ?, username_hmac = ?, username_enc = ? WHERE id = ?')
          .bind(nhPeer, nhPeer, await nameSeal(env, nu), peer.id).run();
        if(wasPeer && wasPeer !== nu) await reserveUsername(env, wasPeer, peer.id);""")

# ---------- pairing by name ----------
rep("""    const found = await db(env).prepare('SELECT id, username, peer_id FROM users WHERE username = ?').bind(uname).all();""",
    """    const unameH = await nameHmac(env, uname);
    const found = await db(env).prepare('SELECT id, username, peer_id FROM users WHERE username = ? OR username_hmac = ?').bind(unameH, unameH).all();""")
rep("""      mine = await db(env).prepare('SELECT id, username, peer_id FROM users WHERE username = ?').bind(wantOwner).first();""",
    """      const wantH = await nameHmac(env, wantOwner);
      mine = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, peer_id FROM users WHERE username = ? OR username_hmac = ?').bind(wantH, wantH).first();""")
rep("""      mine = await db(env).prepare('SELECT id, username, peer_id FROM users WHERE id = ?').bind(me.id).first();
      if(!mine) return j({error: 'unauthorized'}, 401);""",
    """      mine = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, peer_id FROM users WHERE id = ?').bind(me.id).first();
      if(!mine) return j({error: 'unauthorized'}, 401);""")
rep("""      if(wantOwner && wantOwner !== String(mine.username || '').toLowerCase()){
        if(!(await isOwner(env, me))) return j({error: 'هذا الإعداد للمالك فقط'}, 403);
        const named = await db(env).prepare('SELECT id, username, peer_id FROM users WHERE username = ?').bind(wantOwner).first();""",
    """      const mineName = (await openedNames(env, mine)).username.toLowerCase();
      if(wantOwner && wantOwner !== mineName){
        if(!(await isOwner(env, me))) return j({error: 'هذا الإعداد للمالك فقط'}, 403);
        const wantH2 = await nameHmac(env, wantOwner);
        const named = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, peer_id FROM users WHERE username = ? OR username_hmac = ?').bind(wantH2, wantH2).first();""")

# ---------- a provisioning code named by account ----------
rep("""      peer = await db(env).prepare('SELECT id FROM users WHERE username = ?').bind(puname).first();""",
    """      const punameH = await nameHmac(env, puname);
      peer = await db(env).prepare('SELECT id FROM users WHERE username = ? OR username_hmac = ?').bind(punameH, punameH).first();""")

open(p, 'w').write(s)
print('part 4 ok')
