/* Demo mode: the whole UI against an in-memory fake server, so previews and tests never
   touch the real thread. Opened with ?demo=1 (the sandbox build uses it by default). */
(function(){
  var sandbox = location.hostname.indexOf('skin-preview') > -1;
  if(!sandbox && location.search.indexOf('demo=1') < 0) return;

  var peer = {id: 2, username: 'ammon', displayName: 'Ammon'};
  var me = {id: 1, username: 'demo', displayName: 'Demo', isOwner: true};
  var nextId = 100;
  var now = Date.now();
  var msgs = [
    {id: 91, mine: false, kind: 'text', body: 'الرسالة دي للعرض بس 😄', createdAt: now - 900000, deliveredAt: now - 890000, readAt: now - 880000},
    {id: 92, mine: true, kind: 'text', body: 'تمام، دي نسخة تجريبية مش الشات الحقيقي 👍', createdAt: now - 840000, deliveredAt: now - 830000, readAt: now - 820000},
    {id: 93, mine: false, kind: 'text', body: 'استخدم الإيموجي من الزرار اللي جنب خانة الكتابة 🎉🔥', createdAt: now - 600000, deliveredAt: now - 590000},
    {id: 94, mine: true, kind: 'text', body: 'وجرب الرد على رسالة معينة، الاقتباس بيبان فوق ✨', createdAt: now - 560000, deliveredAt: now - 550000, replyTo: 93,
      reply: {id: 93, kind: 'text', body: 'استخدم الإيموجي من الزرار اللي جنب خانة الكتابة 🎉🔥', mine: false, deleted: false}},
    {id: 95, mine: false, kind: 'text', body: 'حلو أوي 😍', createdAt: now - 300000,
      reactions: [{e: '❤️', n: 1, mine: false}]},
    {id: 96, mine: true, kind: 'poll', body: JSON.stringify({q: 'ناكل إيه النهاردة؟', o: ['كشري', 'بيتزا', 'شاورما', 'فطير'], multi: true}),
      createdAt: now - 240000, votes: [2, 1, 0, 1], myVotes: [0, 3], myVote: 0},
    {id: 97, mine: false, kind: 'contact', body: JSON.stringify({n: 'أمون', p: '+201000000000'}), createdAt: now - 180000},
    {id: 98, mine: true, kind: 'location', body: JSON.stringify({lat: 30.04442, lng: 31.23571, acc: 22}), createdAt: now - 120000},
    {id: 99, mine: false, kind: 'file', body: 'فاتورة_النت.pdf', mediaKey: 'demo-file', mediaType: 'application/pdf', mediaSize: 284000, createdAt: now - 60000}
  ];

  function json(obj, status){
    return new Response(JSON.stringify(obj), {status: status || 200, headers: {'content-type': 'application/json'}});
  }
  function replyOf(id){
    if(!id) return null;
    for(var i = 0; i < msgs.length; i++){
      if(msgs[i].id === id) return {id: id, kind: msgs[i].kind, body: msgs[i].body, mine: msgs[i].mine, deleted: !!msgs[i].deletedAt};
    }
    return null;
  }
  function presence(){ return {online: true, lastSeen: Date.now() - 2000, seenRecently: true, alarmSeen: 0}; }

  window.__phDemo = true;
  var realFetch = window.fetch ? window.fetch.bind(window) : null;

  window.fetch = function(input, init){
    var url = String(input && input.url ? input.url : input);
    var path = url.replace(/^https?:\/\/[^/]+/, '').split('?')[0];
    var method = ((init && init.method) || 'GET').toUpperCase();
    var body = {};
    try { if(init && init.body) body = JSON.parse(init.body); } catch(e){}

    if(path.indexOf('/api/') !== 0){
      return realFetch ? realFetch(input, init) : Promise.reject(new Error('no network in demo'));
    }

    if(path.indexOf('/api/media/') === 0){
      var svg = '<svg xmlns="http://www.w3.org/2000/svg" width="900" height="1200">'
        + '<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">'
        + '<stop offset="0" stop-color="#0f4c5c"/><stop offset="0.55" stop-color="#2a9d8f"/><stop offset="1" stop-color="#e9c46a"/></linearGradient></defs>'
        + '<rect width="900" height="1200" fill="url(#g)"/>'
        + '<circle cx="250" cy="330" r="150" fill="#ffffff" opacity="0.25"/>'
        + '<circle cx="640" cy="760" r="220" fill="#000000" opacity="0.18"/>'
        + '<path d="M0 1000 L300 760 L520 980 L720 800 L900 980 L900 1200 L0 1200 Z" fill="#000000" opacity="0.35"/>'
        + '</svg>';
      return Promise.resolve(new Response(svg, {status: 200, headers: {'content-type': 'image/svg+xml'}}));
    }
    if(path === '/api/me') return Promise.resolve(json({user: me, hasPin: false, peer: peer}));
    if(path === '/api/presence') return Promise.resolve(json({peer: presence()}));
    if(path === '/api/thread' || path === '/api/wait'){
      var since = parseInt((url.split('since=')[1] || '0'), 10) || 0;
      var fresh = msgs.filter(function(m){ return m.id > since; }).map(function(m){ return Object.assign({}, m); });
      var payload = {messages: fresh, updates: [], removed: [], t: Date.now(), peer: presence(), purge: 0, timeout: true};
      if(path === '/api/wait') return new Promise(function(res){ setTimeout(function(){ res(json(Object.assign({}, payload, {messages: []}))); }, 1200); });
      return Promise.resolve(json(payload));
    }
    if(path === '/api/upload') return Promise.resolve(json({key: 'demo-up-' + Date.now(), type: 'image/jpeg', size: 12000}));
    if(path === '/api/send'){
      var id = nextId++;
      var m = {id: id, mine: true, kind: body.kind || 'text', body: body.body || null,
        mediaKey: body.mediaKey || null, mediaType: body.mediaType || null, mediaSize: body.mediaSize || null,
        durationMs: body.durationMs || null, createdAt: Date.now(), replyTo: body.replyTo || null};
      if(m.kind === 'poll'){
        var pd = {}; try { pd = JSON.parse(m.body || '{}'); } catch(e){}
        m.votes = new Array((pd.o || []).length).fill(0); m.myVotes = []; m.myVote = -1;
      }
      m.reply = replyOf(m.replyTo);
      msgs.push(m);
      return Promise.resolve(json({message: m, push: []}));
    }
    if(path === '/api/vote'){
      var pv = null;
      msgs.forEach(function(x){ if(x.id === body.id) pv = x; });
      if(!pv) return Promise.resolve(json({error: 'not found'}, 404));
      var pd2 = {}; try { pd2 = JSON.parse(pv.body || '{}'); } catch(e){}
      var cnt = (pd2.o || []).length;
      pv.votes = pv.votes && pv.votes.length === cnt ? pv.votes : new Array(cnt).fill(0);
      var prev = pv.myVotes || [];
      prev.forEach(function(o){ if(pv.votes[o] > 0) pv.votes[o] -= 1; });
      var want = Array.isArray(body.opts) ? body.opts.slice() : [body.opt];
      want = want.filter(function(o){ return typeof o === 'number' && o >= 0 && o < cnt; });
      if(!pd2.multi) want = want.slice(0, 1);
      want.sort(function(a, b){ return a - b; });
      want.forEach(function(o){ pv.votes[o] += 1; });
      pv.myVotes = want; pv.myVote = want.length ? want[0] : -1;
      return Promise.resolve(json({ok: true, id: body.id, votes: pv.votes, myVotes: pv.myVotes}));
    }
    if(path === '/api/msg/react'){
      var target = null;
      msgs.forEach(function(m){ if(m.id === body.id) target = m; });
      if(!target) return Promise.resolve(json({error: 'not found'}, 404));
      target.reactions = (target.reactions || []).filter(function(r){ return !r.mine; });
      if(body.emoji){
        var found = null;
        target.reactions.forEach(function(r){ if(r.e === body.emoji) found = r; });
        if(found) found.n += 1; else target.reactions.push({e: body.emoji, n: 1, mine: false});
        target.reactions.forEach(function(r){ if(r.e === body.emoji) r.mine = true; });
      }
      return Promise.resolve(json({ok: true, id: body.id, reactions: target.reactions, reactedAt: Date.now()}));
    }
    if(path === '/api/msg/edit'){
      msgs.forEach(function(m){ if(m.id === body.id){ m.body = body.body; m.editedAt = Date.now(); } });
      return Promise.resolve(json({ok: true, id: body.id, body: body.body, editedAt: Date.now()}));
    }
    if(path === '/api/msg/delete'){
      msgs.forEach(function(m){ if(m.id === body.id){ if(body.scope === 'all') m.deletedAt = Date.now(); } });
      return Promise.resolve(json({ok: true}));
    }
    if(path === '/api/manage/peer') return Promise.resolve(json({peer: Object.assign({}, peer, {password: 'demo-pass-1234', appSeen: Date.now() - 1000, svcSeen: Date.now() - 2000, alarmSeen: 0})}));
    if(path === '/api/push/key') return Promise.resolve(json({key: null}));
    if(path === '/api/push/subscribe') return Promise.resolve(json({ok: true}));
    if(path === '/api/read') return Promise.resolve(json({ok: true}));
    if(path === '/api/pin/set' || path === '/api/pin/clear' || path === '/api/pin/reset' || path === '/api/pin/verify') return Promise.resolve(json({ok: true, valid: true}));
    if(path === '/api/account/display') return Promise.resolve(json({ok: true, displayName: body.displayName || me.displayName}));
    if(path === '/api/account/username') return Promise.resolve(json({ok: true, username: me.username}));
    if(path === '/api/password') return Promise.resolve(json({ok: true}));
    if(path === '/api/logout') return Promise.resolve(json({ok: true}));
    return Promise.resolve(json({ok: true}));
  };

  /* the app boots signed in when a token exists */
  try { localStorage.setItem('ph_t', 'demo-token-000000000'); localStorage.setItem('ph_purge', '0'); } catch(e){}
})();
