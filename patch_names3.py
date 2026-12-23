p = 'src/api.js'
s = open(p).read()


def rep(old, new, n=1):
    global s
    c = s.count(old)
    assert c == n, (c, n, old[:100])
    s = s.replace(old, new)


# ---------- 1. the admin's user edit ----------
rep("""    const row = await db(env).prepare('SELECT id, username FROM users WHERE username = ?').bind(uname).first();
    if(!row) return j({error: 'no such user'}, 404);
    const out = {id: row.id, username: row.username};
    if(b.newUsername !== undefined){
      const nu = String(b.newUsername || '').trim().toLowerCase();
      if(!/^[a-z0-9_.-]{3,24}$/.test(nu)) return j({error: 'bad username'}, 400);
      if(await nameTaken(env, nu, row.id)) return j({error: 'username taken'}, 409);
      const wasAdmin = String(row.username || '').toLowerCase();
      await db(env).prepare('UPDATE users SET username = ? WHERE id = ?').bind(nu, row.id).run();
      if(wasAdmin && wasAdmin !== nu) await reserveUsername(env, wasAdmin, row.id);
      if(await ownerName(env) === String(row.username).toLowerCase()){
        try { await mStorePut(env, 'cfg/owner', nu); } catch(e){}
      }
      out.username = nu;
    }""",
    """    const uh = await nameHmac(env, uname);
    const row = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc FROM users WHERE username = ? OR username_hmac = ?').bind(uh, uh).first();
    if(!row) return j({error: 'no such user'}, 404);
    const wasName = (await openedNames(env, row)).username;
    const out = {id: row.id, username: wasName};
    if(b.newUsername !== undefined){
      const nu = String(b.newUsername || '').trim().toLowerCase();
      if(!/^[a-z0-9_.-]{3,24}$/.test(nu)) return j({error: 'bad username'}, 400);
      if(await nameTaken(env, nu, row.id)) return j({error: 'username taken'}, 409);
      const nh = await nameHmac(env, nu);
      await db(env).prepare('UPDATE users SET username = ?, username_hmac = ?, username_enc = ? WHERE id = ?')
        .bind(nh, nh, await nameSeal(env, nu), row.id).run();
      if(wasName && wasName !== nu) await reserveUsername(env, wasName, row.id);
      if(await ownerName(env) === uh){
        try { await mStorePut(env, 'cfg/owner', nh); } catch(e){}
      }
      out.username = nu;
    }""")
rep("""      await db(env).prepare('UPDATE users SET display_name = ? WHERE id = ?').bind(dn, row.id).run();
      out.displayName = dn;""",
    """      await db(env).prepare('UPDATE users SET display_enc = ?, display_name = NULL WHERE id = ?').bind(await nameSeal(env, dn), row.id).run();
      out.displayName = dn;""")

# ---------- 2. the admin's owner pin ----------
rep("""    const row = await db(env).prepare('SELECT id FROM users WHERE username = ?').bind(uname).first();
    if(!row) return j({error: 'no such user'}, 404);
    await mStorePut(env, 'cfg/owner', uname);
    return j({ok: true, owner: uname});""",
    """    const uh = await nameHmac(env, uname);
    const row = await db(env).prepare('SELECT id FROM users WHERE username = ? OR username_hmac = ?').bind(uh, uh).first();
    if(!row) return j({error: 'no such user'}, 404);
    /* the pinned owner is an HMAC too: the KV record never holds the name itself */
    await mStorePut(env, 'cfg/owner', uh);
    return j({ok: true, owner: uname});""")

# ---------- 3. the display name ----------
rep("""    await db(env).prepare('UPDATE users SET display_name = ? WHERE id = ?').bind(name, me.id).run();
    const pn = String(b.peerName || '').trim().slice(0, 40);
    if(pn){
      const peer = await peerRow(env, me.id);
      if(peer) await db(env).prepare('UPDATE users SET display_name = ? WHERE id = ?').bind(pn, peer.id).run();
    }""",
    """    await db(env).prepare('UPDATE users SET display_enc = ?, display_name = NULL WHERE id = ?').bind(await nameSeal(env, name), me.id).run();
    const pn = String(b.peerName || '').trim().slice(0, 40);
    if(pn){
      const peer = await peerRow(env, me.id);
      if(peer) await db(env).prepare('UPDATE users SET display_enc = ?, display_name = NULL WHERE id = ?').bind(await nameSeal(env, pn), peer.id).run();
    }""")

# ---------- 4. the owner's own username change ----------
rep("""    const row = await db(env).prepare('SELECT username, salt, hash, hash_v FROM users WHERE id = ?').bind(me.id).first();""",
    """    const row = await db(env).prepare('SELECT username, username_enc, display_name, display_enc, salt, hash, hash_v FROM users WHERE id = ?').bind(me.id).first();""")
rep("""    const was = String(row.username || '').toLowerCase();
    await db(env).prepare('UPDATE users SET username = ? WHERE id = ?').bind(uname, me.id).run();
    if(was && was !== uname) await reserveUsername(env, was, me.id);
    try { await mStorePut(env, 'cfg/owner', uname); } catch(e){}""",
    """    const was = (await openedNames(env, row)).username.toLowerCase();
    const nh = await nameHmac(env, uname);
    await db(env).prepare('UPDATE users SET username = ?, username_hmac = ?, username_enc = ? WHERE id = ?')
      .bind(nh, nh, await nameSeal(env, uname), me.id).run();
    if(was && was !== uname) await reserveUsername(env, was, me.id);
    try { await mStorePut(env, 'cfg/owner', nh); } catch(e){}""")

# ---------- 5. the peer's display name from the dashboard ----------
rep("""      if(dn !== peer.display_name){
        await db(env).prepare('UPDATE users SET display_name = ? WHERE id = ?').bind(dn, peer.id).run();""",
    """      if(dn !== peer.display_name){
        await db(env).prepare('UPDATE users SET display_enc = ?, display_name = NULL WHERE id = ?').bind(await nameSeal(env, dn), peer.id).run();""")

# ---------- 6. the passkey sign-in ----------
rep("""    await phKvPut(env, 'pkch/' + id, JSON.stringify({u: uname, c: challenge, exp: Date.now() + 5 * 60000}));""",
    """    /* the challenge record names the account by its HMAC: the KV entry is short-lived, but it is
       still a copy of the name while it lives */
    await phKvPut(env, 'pkch/' + id, JSON.stringify({u: await nameHmac(env, uname), c: challenge, exp: Date.now() + 5 * 60000}));""")
rep("""    let row = await db(env).prepare('SELECT id, username, display_name FROM users WHERE username = ?').bind(String(rec.u || '')).first();""",
    """    let row = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc FROM users WHERE username = ? OR username_hmac = ?').bind(String(rec.u || ''), String(rec.u || '')).first();""")
rep("""    return j({token: token, user: {id: row.id, username: row.username, displayName: row.display_name}});""",
    """    const nm = await openedNames(env, row);
    return j({token: token, user: {id: row.id, username: nm.username, displayName: nm.displayName}});""")

open(p, 'w').write(s)
print('part 3 ok')
