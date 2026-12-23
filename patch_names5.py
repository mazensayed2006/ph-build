p = 'src/api.js'
s = open(p).read()
a = """    rows.forEach(function(u){
      const id = Number(u.id);
      const name = String(u.username || '').toLowerCase();
      const peer = Number(u.peer_id || 0);"""
b = """    for(const u of rows){
      const id = Number(u.id);
      const ownerRow = await sameName(env, u.username, owner);
      const peer = Number(u.peer_id || 0);"""
assert s.count(a) == 1
s = s.replace(a, b)
a2 = """      if(owner && name === owner) blocked.push({kind: 'app', id: id, username: u.username, reason: 'owner'});
      else if(peer && CLEANUP_ACCOUNT_IDS.indexOf(peer) < 0) blocked.push({kind: 'app', id: id, username: u.username, reason: 'paired', peer: peer});
      else ids.push(id);
    });"""
b2 = """      if(owner && ownerRow) blocked.push({kind: 'app', id: id, username: u.username, reason: 'owner'});
      else if(peer && CLEANUP_ACCOUNT_IDS.indexOf(peer) < 0) blocked.push({kind: 'app', id: id, username: u.username, reason: 'paired', peer: peer});
      else ids.push(id);
    }"""
assert s.count(a2) == 1
s = s.replace(a2, b2)
a3 = """    appRows.forEach(function(u){
      const name = String(u.username || '').toLowerCase();
      if(owner && name === owner) blocked.push({kind: 'app', id: Number(u.id), username: u.username, reason: 'owner'});
      else if(Number(u.peer_id || 0)) blocked.push({kind: 'app', id: Number(u.id), username: u.username, reason: 'paired'});
      else appIds.push(Number(u.id));
    });"""
b3 = """    for(const u of appRows){
      if(owner && await sameName(env, u.username, owner)) blocked.push({kind: 'app', id: Number(u.id), username: u.username, reason: 'owner'});
      else if(Number(u.peer_id || 0)) blocked.push({kind: 'app', id: Number(u.id), username: u.username, reason: 'paired'});
      else appIds.push(Number(u.id));
    }"""
assert s.count(a3) == 1
s = s.replace(a3, b3)
open(p, 'w').write(s)
print('sameName wired')
