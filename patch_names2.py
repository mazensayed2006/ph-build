p = 'src/api.js'
s = open(p).read()


def rep(old, new, n=1):
    global s
    c = s.count(old)
    assert c == n, (c, n, old[:100])
    s = s.replace(old, new)


# ---------- A. sessionUser ----------
rep("""    'SELECT s.expires_at, s.created_at, u.id, u.username, u.display_name, u.app_seen, u.svc_seen, u.alarm_seen, u.sess_after FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.token = ?'""",
    """    'SELECT s.expires_at, s.created_at, u.id, u.username, u.username_enc, u.display_name, u.display_enc, u.app_seen, u.svc_seen, u.alarm_seen, u.sess_after FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.token = ?'""")
rep("""    return {id: row.id, username: row.username, displayName: row.display_name, appSeen: row.app_seen, svcSeen: row.svc_seen, alarmSeen: row.alarm_seen, token: t};""",
    """    const nm = await openedNames(env, row);
    return {id: row.id, username: nm.username, displayName: nm.displayName, appSeen: row.app_seen, svcSeen: row.svc_seen, alarmSeen: row.alarm_seen, token: t};""")
rep("""    'SELECT id, username, display_name, app_seen, svc_seen, alarm_seen, sess_after FROM users WHERE id = ?'""",
    """    'SELECT id, username, username_enc, display_name, display_enc, app_seen, svc_seen, alarm_seen, sess_after FROM users WHERE id = ?'""")
rep("""  return {id: u.id, username: u.username, displayName: u.display_name, appSeen: u.app_seen, svcSeen: u.svc_seen, alarmSeen: u.alarm_seen, token: t};""",
    """  const nm2 = await openedNames(env, u);
  return {id: u.id, username: nm2.username, displayName: nm2.displayName, appSeen: u.app_seen, svcSeen: u.svc_seen, alarmSeen: u.alarm_seen, token: t};""")

# ---------- B. peerRow / peerRowAdmin ----------
rep("""      const p = await db(env).prepare('SELECT ' + c + ' FROM users WHERE id = ?').bind(me.peer_id).first();
      if(p) return p;""",
    """      const p = await db(env).prepare('SELECT ' + c + ' FROM users WHERE id = ?').bind(me.peer_id).first();
      if(p) return await withNames(env, p);""")
rep("""  return await db(env).prepare('SELECT ' + c + ' FROM users WHERE id != ? ORDER BY id LIMIT 1').bind(me.id).first();""",
    """  return await withNames(env, await db(env).prepare('SELECT ' + c + ' FROM users WHERE id != ? ORDER BY id LIMIT 1').bind(me.id).first());""")

# ---------- C. the reactors' names ----------
rep("""      const us = await db(env).prepare('SELECT id, username, display_name, avatar_key FROM users WHERE id IN (' + uids.map(() => '?').join(',') + ')').bind(...uids).all();
      (us.results || []).forEach(u => { who[u.id] = {id: u.id, name: u.display_name || u.username || '', avatar: u.avatar_key || null}; });""",
    """      const us = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, avatar_key FROM users WHERE id IN (' + uids.map(() => '?').join(',') + ')').bind(...uids).all();
      for(const u of (us.results || [])){
        const nm = await openedNames(env, u);
        who[u.id] = {id: u.id, name: nm.displayName || nm.username || '', avatar: u.avatar_key || null};
      }""")

# ---------- D. the three admin lists ----------
rep("""    const rows = await db(env).prepare('SELECT id, username, display_name, created_at FROM users ORDER BY id').all();""",
    """    const rows = {results: await withNamesAll(env, (await db(env).prepare('SELECT id, username, display_name, created_at FROM users ORDER BY id').all()).results)};""", 2)
rep("""    const users = await db(env).prepare('SELECT id, username, display_name, created_at FROM users ORDER BY id').all();""",
    """    const users = {results: await withNamesAll(env, (await db(env).prepare('SELECT id, username, display_name, created_at FROM users ORDER BY id').all()).results)};""", 1)

# ---------- E. register ----------
rep("""    let res;
    try {
      res = await db(env).prepare('INSERT INTO users (username, display_name, salt, hash, created_at, hash_v) VALUES (?,?,?,?,?,?)')
        .bind(username, displayName, salt, hash, Date.now(), KDF_VER).run();""",
    """    /* the row keeps the name twice and never in the clear: the HMAC is what a lookup finds, the
       sealed copy is what a screen shows */
    const unameH = await nameHmac(env, username);
    const unameEnc = await nameSeal(env, username);
    const dnameEnc = await nameSeal(env, displayName);
    let res;
    try {
      res = await db(env).prepare('INSERT INTO users (username, display_name, salt, hash, created_at, hash_v, username_hmac, username_enc, display_enc) VALUES (?,?,?,?,?,?,?,?,?)')
        .bind(unameH, null, salt, hash, Date.now(), KDF_VER, unameH, unameEnc, dnameEnc).run();""")

# ---------- F. login ----------
rep("""    let row = await db(env).prepare('SELECT id, username, display_name, salt, hash, hash_v FROM users WHERE username = ?').bind(username).first();
    if(!row){
      const alt = await aliasOwner(env, username);
      if(alt) row = await db(env).prepare('SELECT id, username, display_name, salt, hash, hash_v FROM users WHERE id = ?').bind(alt).first();
    }""",
    """    const unameH = await nameHmac(env, username);
    let row = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, salt, hash, hash_v FROM users WHERE username = ? OR username_hmac = ?').bind(unameH, unameH).first();
    if(!row){
      const alt = await aliasOwner(env, username);
      if(alt) row = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, salt, hash, hash_v FROM users WHERE id = ?').bind(alt).first();
    }""")
rep("""    const token = await makeSession(env, row.id);
    return j({token: token, user: {id: row.id, username: row.username, displayName: row.display_name, isOwner: await isOwner(env, row)}});""",
    """    const token = await makeSession(env, row.id);
    const nm = await openedNames(env, row);
    return j({token: token, user: {id: row.id, username: nm.username, displayName: nm.displayName, isOwner: await isOwner(env, {username: nm.username})}});""")

# ---------- G. alias / reserve / taken ----------
rep("""async function aliasOwner(env, uname){
  try {
    const r = await db(env).prepare('SELECT user_id FROM username_alias WHERE username = ?').bind(String(uname || '').toLowerCase()).first();
    return r ? Number(r.user_id) : null;
  } catch(e){ return null; }
}""",
    """async function aliasOwner(env, uname){
  try {
    const name = String(uname || '').trim().toLowerCase();
    const h = await nameHmac(env, name);
    /* the HMAC is what a backfilled row carries; the plaintext column is the fallback for a row
       that has not been through the backfill yet */
    const r = await db(env).prepare('SELECT user_id FROM username_alias WHERE name_hmac = ? OR username = ?').bind(h, name).first();
    return r ? Number(r.user_id) : null;
  } catch(e){ return null; }
}""")
rep("""async function reserveUsername(env, uname, userId){
  const u = String(uname || '').trim().toLowerCase();
  if(!u || !userId) return;
  try {
    await db(env).prepare('INSERT OR IGNORE INTO username_alias (username, user_id, created_at) VALUES (?,?,?)')
      .bind(u, userId, Date.now()).run();
  } catch(e){}
}""",
    """async function reserveUsername(env, uname, userId){
  const u = String(uname || '').trim().toLowerCase();
  if(!u || !userId) return;
  try {
    /* the alias is the name nobody may take again, so it is kept the way a username is: the HMAC
       in the column a lookup reads, and nothing of the name itself */
    const h = await nameHmac(env, u);
    await db(env).prepare('INSERT OR IGNORE INTO username_alias (username, user_id, created_at, name_hmac) VALUES (?,?,?,?)')
      .bind(h, userId, Date.now(), h).run();
  } catch(e){}
}""")
rep("""async function nameTaken(env, uname, exceptId){
  const taken = await db(env).prepare('SELECT id FROM users WHERE username = ? AND id != ?').bind(uname, exceptId).first();""",
    """async function nameTaken(env, uname, exceptId){
  const h = await nameHmac(env, uname);
  const taken = await db(env).prepare('SELECT id FROM users WHERE (username = ? OR username_hmac = ?) AND id != ?').bind(h, h, exceptId).first();""")

# ---------- H. the owner's name ----------
rep("""async function ownerName(env){
  try { const k = await mStoreGet(env, 'cfg/owner'); if(k && String(k).trim()) return String(k).trim().toLowerCase(); } catch(e){}
  const r = await db(env).prepare('SELECT username FROM users ORDER BY id LIMIT 1').first();
  return r ? String(r.username).toLowerCase() : null;
}
async function isOwner(env, me){ return !!me && String(me.username).toLowerCase() === await ownerName(env); }""",
    """/* The owner is named by the HMAC of their name: the KV record and the users row both carry that,
   and a record written before this build carries the plaintext name, which is hashed here once. */
async function ownerName(env){
  try {
    const k = await mStoreGet(env, 'cfg/owner');
    const v = k ? String(k).trim().toLowerCase() : '';
    if(v) return looksHmac(v) ? v : await nameHmac(env, v);
  } catch(e){}
  const r = await db(env).prepare('SELECT username, username_hmac FROM users ORDER BY id LIMIT 1').first();
  if(!r) return null;
  const v = String(r.username_hmac || r.username || '').toLowerCase();
  return looksHmac(v) ? v : await nameHmac(env, v);
}
async function isOwner(env, me){
  if(!me || !me.username) return false;
  return await nameHmac(env, me.username) === await ownerName(env);
}""")

open(p, 'w').write(s)
print('part 2 ok')
