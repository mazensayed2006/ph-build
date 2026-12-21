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
    {id: 951, mine: false, kind: 'image', mediaKey: 'm/demo-img', mediaType: 'image/jpeg', mediaSize: 386000, createdAt: now - 837000},
    {id: 952, mine: false, kind: 'image', mediaKey: 'm/demo-img2', mediaType: 'image/jpeg', mediaSize: 412000, createdAt: now - 836000},
    {id: 953, mine: true, kind: 'image', mediaKey: 'm/demo-img3', mediaType: 'image/jpeg', mediaSize: 398000, createdAt: now - 835500, deliveredAt: now - 835000, readAt: now - 834000},
    {id: 950, mine: false, kind: 'voice', mediaKey: 'm/demo-voice', mediaType: 'audio/mp4', mediaSize: 41200, durationMs: 14000, createdAt: now - 838000, deliveredAt: now - 837000},
    {id: 921, mine: true, kind: 'text', body: 'ده مثال لرسالة محوّلة', createdAt: now - 835000, deliveredAt: now - 834000, readAt: now - 833000, fwd: 1},
    {id: 93, mine: false, kind: 'text', body: 'استخدم الإيموجي من الزرار اللي جنب خانة الكتابة 🎉🔥', createdAt: now - 600000, deliveredAt: now - 590000},
    {id: 94, mine: true, kind: 'text', body: 'وجرب الرد على رسالة معينة، الاقتباس بيبان فوق ✨', createdAt: now - 560000, deliveredAt: now - 550000, replyTo: 93,
      reply: {id: 93, kind: 'text', body: 'استخدم الإيموجي من الزرار اللي جنب خانة الكتابة 🎉🔥', mine: false, deleted: false}},
    {id: 95, mine: false, kind: 'text', body: 'حلو أوي 😍', createdAt: now - 300000,
      reactions: [{e: '❤️', n: 1, mine: false, users: [{id: 2, name: 'Ammon', avatar: null, me: false}]}]},
    {id: 96, mine: true, kind: 'poll', body: JSON.stringify({q: 'ناكل إيه النهاردة؟', o: ['كشري', 'بيتزا', 'شاورما', 'فطير'], multi: true}),
      createdAt: now - 240000, votes: [2, 1, 0, 1], myVotes: [0, 3], myVote: 0},
    {id: 97, mine: false, kind: 'contact', body: JSON.stringify({n: 'أمون', p: '+201000000000'}), createdAt: now - 180000},
    {id: 98, mine: true, kind: 'location', body: JSON.stringify({lat: 30.04442, lng: 31.23571, acc: 22}), createdAt: now - 120000},
    {id: 99, mine: false, kind: 'file', body: 'فاتورة_النت.pdf', mediaKey: 'demo-file', mediaType: 'application/pdf', mediaSize: 284000, createdAt: now - 60000},
    {id: 1000, mine: true, kind: 'text', body: 'وصلت الرسالة؟', createdAt: now - 40000},
    {id: 1001, mine: true, kind: 'text', body: 'بعتلك الصورة', createdAt: now - 30000, deliveredAt: now - 29000},
    {id: 2001, mine: false, kind: 'text', body: 'النهاردة الجو حلو والدنيا هادية، هننزل نتمشى بعد الضهر ونرجع بدري قبل ما الدنيا تزحم.', createdAt: now - 25000},
    {id: 2002, mine: true, kind: 'text', body: 'The build finished early today, so we can review the whole thing before the meeting starts and still ship it on time.', createdAt: now - 20000},
    {id: 2003, mine: false, kind: 'text', body: 'الاجتماع اتأجل، خلينا نعمل review للكود الأول وبعدين نبعت الـ build الجديد للناس.', createdAt: now - 15000},
    {id: 2004, mine: true, kind: 'text', body: 'We should test the update first, وبعد كده نقرر إذا هننزله النهاردة ولا نستنى لبكرة الصبح.', createdAt: now - 10000},
    {id: 2005, mine: false, kind: 'text', body: 'الرسالة دي عليها تفاعل من الاتنين، دوس على التفاعل تشوف مين عملها.', createdAt: now - 8000,
      reactions: [{e: '❤️', n: 2, mine: true, users: [{id: 2, name: 'Ammon', avatar: null, me: false}, {id: 1, name: 'Demo', avatar: null, me: true}]}]},
    {id: 1002, mine: true, kind: 'text', body: 'تمام، شوفتها', createdAt: now - 20000, deliveredAt: now - 19000, readAt: now - 18000}
  ];

  /* ?demo=long: a longer thread, so a search hit can be shown to exist in a message that is
     older than the painted window. the seeds sit below the demo's own ids, so the newest
     messages on screen never include them. */
  if(location.search.indexOf('long') > -1){
    var seedMsgs = [];
    var seedBase = now - 86400000;
    for(var si = 1; si <= 80; si++){
      var pad = ('00' + si).slice(-3);
      seedMsgs.push({id: si, mine: si % 2 === 0, kind: 'text',
        body: 'رسالة قديمة رقم ' + si + ' — zseed' + pad,
        createdAt: seedBase + si * 60000,
        deliveredAt: seedBase + si * 60000 + 1000,
        readAt: seedBase + si * 60000 + 2000});
    }
    msgs = seedMsgs.concat(msgs);
  }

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
  /* the demo's pictures live in the same media cache the real app reads, so the <img> loader
     (which never goes through the patched fetch) finds them exactly as it would find a real one */
  function demoSvg(key){
    var seed = 0; for(var k = 0; k < key.length; k++) seed = (seed * 31 + key.charCodeAt(k)) % 360;
    var h1 = seed, h2 = (seed + 60) % 360, h3 = (seed + 140) % 360;
    return '<svg xmlns="http://www.w3.org/2000/svg" width="900" height="1200">'
      + '<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">'
      + '<stop offset="0" stop-color="hsl(' + h1 + ',55%,32%)"/><stop offset="0.55" stop-color="hsl(' + h2 + ',55%,45%)"/>'
      + '<stop offset="1" stop-color="hsl(' + h3 + ',65%,62%)"/></linearGradient></defs>'
      + '<rect width="900" height="1200" fill="url(#g)"/>'
      + '<circle cx="250" cy="330" r="150" fill="#ffffff" opacity="0.25"/>'
      + '<circle cx="640" cy="760" r="220" fill="#000000" opacity="0.18"/>'
      + '<path d="M0 1000 L300 760 L520 980 L720 800 L900 980 L900 1200 L0 1200 Z" fill="#000000" opacity="0.35"/>'
      + '<text x="60" y="140" fill="#ffffff" opacity="0.75" font-family="sans-serif" font-size="54">' + key + '</text>'
      + '</svg>';
  }
  window.__phDemoMedia = function(key){
    if(String(key).indexOf('img') > -1) return 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(demoSvg(key));
    return null;
  };
  try {
    if(window.caches) caches.open('ph-media-v1').then(function(c){
      ['m/demo-img', 'm/demo-img2', 'm/demo-img3'].forEach(function(k){
        c.put('/api/media/' + k, new Response(demoSvg(k), {status: 200, headers: {'content-type': 'image/svg+xml'}}));
      });
    }).catch(function(){});
  } catch(e){}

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

    if(path.indexOf('/api/media/') === 0 && path.indexOf('voice') > -1){
      /* a real little wav, so the wave in the bubble is read from sound, not drawn from nothing */
      var rate = 8000, secs = 3, n = rate * secs;
      var buf = new ArrayBuffer(44 + n * 2), dv = new DataView(buf);
      var w = function(off, str){ for(var i = 0; i < str.length; i++) dv.setUint8(off + i, str.charCodeAt(i)); };
      w(0, 'RIFF'); dv.setUint32(4, 36 + n * 2, true); w(8, 'WAVEfmt ');
      dv.setUint32(16, 16, true); dv.setUint16(20, 1, true); dv.setUint16(22, 1, true);
      dv.setUint32(24, rate, true); dv.setUint32(28, rate * 2, true); dv.setUint16(32, 2, true); dv.setUint16(34, 16, true);
      w(36, 'data'); dv.setUint32(40, n * 2, true);
      for(var i2 = 0; i2 < n; i2++){
        var t = i2 / rate;
        var env = 0.25 + 0.75 * Math.abs(Math.sin(t * 2.1)) * (0.5 + 0.5 * Math.sin(t * 7.3));
        var v = Math.sin(2 * Math.PI * 190 * t) * 0.6 + Math.sin(2 * Math.PI * 420 * t) * 0.3;
        dv.setInt16(44 + i2 * 2, Math.max(-1, Math.min(1, v * env)) * 26000, true);
      }
      return Promise.resolve(new Response(buf, {status: 200, headers: {'content-type': 'audio/wav'}}));
    }
    if(path.indexOf('/api/media/') === 0){
      var seed = 0; for(var k = 0; k < path.length; k++) seed = (seed * 31 + path.charCodeAt(k)) % 360;
      var h1 = seed, h2 = (seed + 60) % 360, h3 = (seed + 140) % 360;
      var svg = '<svg xmlns="http://www.w3.org/2000/svg" width="900" height="1200">'
        + '<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">'
        + '<stop offset="0" stop-color="hsl(' + h1 + ',55%,32%)"/><stop offset="0.55" stop-color="hsl(' + h2 + ',55%,45%)"/><stop offset="1" stop-color="hsl(' + h3 + ',65%,62%)"/></linearGradient></defs>'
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
    if(path === '/api/up/init') return Promise.resolve(json({id: 'demo' + Date.now().toString(36), chunk: 2097152, size: body.size || 0, type: body.type || 'image/jpeg'}));
    if(path === '/api/up/part') return Promise.resolve(json({ok: true}));
    if(path === '/api/up/done') return Promise.resolve(json({key: 'demo-up-' + Date.now(), type: body.type || 'image/jpeg', size: 12000}));
    if(path === '/api/attach'){
      var am = null; msgs.forEach(function(x){ if(x.id === body.id) am = x; });
      if(am){ am.mediaKey = body.mediaKey || am.mediaKey; am.mediaType = body.mediaType || am.mediaType; am.mediaSize = body.mediaSize || am.mediaSize; }
      return Promise.resolve(json({ok: true}));
    }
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
    if(path === '/api/safety'){
      return json({mine: 'a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4', peer: 'ffeeddccbbaa99887766554433221100ffeeddcc',
        number: '483920174655028391746550283917465502839174655028391746550283', peerName: 'Ammon'});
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
  /* the demo build's stand-in for the phone's media store, so the + panel's recent row has
     something in it when there is no native bridge. Production never sees this. */
  window.__phDemoMedia = [
    {id:'d1', mime:'image/jpeg', name:'IMG_2411.jpg', size:300000, date:1000, thumb:'data:image/svg+xml,%3Csvg xmlns="http://www.w3.org/2000/svg" width="300" height="300"%3E%3Cdefs%3E%3ClinearGradient id="g" x1="0" y1="0" x2="1" y2="1"%3E%3Cstop offset="0" stop-color="%237bbf8e"/%3E%3Cstop offset="1" stop-color="%233f7a56"/%3E%3C/linearGradient%3E%3C/defs%3E%3Crect width="300" height="300" fill="url(%23g)"/%3E%3C/svg%3E'},
    {id:'d2', mime:'image/jpeg', name:'IMG_2409.jpg', size:301000, date:999, thumb:'data:image/svg+xml,%3Csvg xmlns="http://www.w3.org/2000/svg" width="300" height="300"%3E%3Cdefs%3E%3ClinearGradient id="g" x1="0" y1="0" x2="1" y2="1"%3E%3Cstop offset="0" stop-color="%23d9a26b"/%3E%3Cstop offset="1" stop-color="%238a5a33"/%3E%3C/linearGradient%3E%3C/defs%3E%3Crect width="300" height="300" fill="url(%23g)"/%3E%3C/svg%3E'},
    {id:'d3', mime:'video/mp4', name:'VID_2408.mp4', size:302000, date:998, durationMs:12000, thumb:'data:image/svg+xml,%3Csvg xmlns="http://www.w3.org/2000/svg" width="300" height="300"%3E%3Cdefs%3E%3ClinearGradient id="g" x1="0" y1="0" x2="1" y2="1"%3E%3Cstop offset="0" stop-color="%236f9ed8"/%3E%3Cstop offset="1" stop-color="%2333507f"/%3E%3C/linearGradient%3E%3C/defs%3E%3Crect width="300" height="300" fill="url(%23g)"/%3E%3C/svg%3E'},
    {id:'d4', mime:'image/jpeg', name:'IMG_2406.jpg', size:303000, date:997, thumb:'data:image/svg+xml,%3Csvg xmlns="http://www.w3.org/2000/svg" width="300" height="300"%3E%3Cdefs%3E%3ClinearGradient id="g" x1="0" y1="0" x2="1" y2="1"%3E%3Cstop offset="0" stop-color="%23c9a2d9"/%3E%3Cstop offset="1" stop-color="%236b3f8a"/%3E%3C/linearGradient%3E%3C/defs%3E%3Crect width="300" height="300" fill="url(%23g)"/%3E%3C/svg%3E'},
    {id:'d5', mime:'image/jpeg', name:'IMG_2404.jpg', size:304000, date:996, thumb:'data:image/svg+xml,%3Csvg xmlns="http://www.w3.org/2000/svg" width="300" height="300"%3E%3Cdefs%3E%3ClinearGradient id="g" x1="0" y1="0" x2="1" y2="1"%3E%3Cstop offset="0" stop-color="%23e0c96b"/%3E%3Cstop offset="1" stop-color="%238a7433"/%3E%3C/linearGradient%3E%3C/defs%3E%3Crect width="300" height="300" fill="url(%23g)"/%3E%3C/svg%3E'},
    {id:'d6', mime:'video/mp4', name:'VID_2402.mp4', size:305000, date:995, durationMs:31000, thumb:'data:image/svg+xml,%3Csvg xmlns="http://www.w3.org/2000/svg" width="300" height="300"%3E%3Cdefs%3E%3ClinearGradient id="g" x1="0" y1="0" x2="1" y2="1"%3E%3Cstop offset="0" stop-color="%238ad0d9"/%3E%3Cstop offset="1" stop-color="%2333707f"/%3E%3C/linearGradient%3E%3C/defs%3E%3Crect width="300" height="300" fill="url(%23g)"/%3E%3C/svg%3E'}
  ];
})();

/* A stand-in for the phone's bridge, so the media path can be walked in a browser: the strip fills
   from mediaList, a tile's thumbnail comes from mediaThumb exactly as the phone's does, and the
   editor opens on that picture. Nothing here reaches the network or the real thread. */
(function(){
  var sandbox = location.hostname.indexOf('skin-preview') > -1;
  if(!sandbox && location.search.indexOf('demo=1') < 0) return;
  function swatch(label, w, h){
    var c = document.createElement('canvas'); c.width = w || 480; c.height = h || 480;
    var x = c.getContext('2d');
    var g = x.createLinearGradient(0, 0, c.width, c.height);
    g.addColorStop(0, '#2f6f4e'); g.addColorStop(1, '#1d4a7a');
    x.fillStyle = g; x.fillRect(0, 0, c.width, c.height);
    x.fillStyle = 'rgba(255,255,255,.85)';
    x.font = 'bold ' + Math.round(c.width / 8) + 'px sans-serif';
    x.textAlign = 'center'; x.textBaseline = 'middle';
    x.fillText(label, c.width / 2, c.height / 2);
    return c.toDataURL('image/jpeg', 0.8);
  }
  var items = [
    {id: 1, mime: 'image/jpeg', name: 'one.jpg'},
    {id: 2, mime: 'image/jpeg', name: 'two.jpg'},
    {id: 3, mime: 'video/mp4', name: 'clip.mp4', dur: 9000}
  ];
  window.PhoneHealthBridge = {
    mediaAllowed: function(){ return true; },
    askMedia: function(){},
    mediaList: function(){ return JSON.stringify(items); },
    mediaListFrom: function(offset, limit){
      var total = 300, out = [];
      for(var i = offset; i < Math.min(total, offset + (limit || 60)); i++){
        out.push({id: 10000 + i, mime: (i % 7 === 3) ? 'video/mp4' : 'image/jpeg', name: 'IMG_' + i + (i % 7 === 3 ? '.mp4' : '.jpg'), size: 240000 + i});
      }
      return JSON.stringify(out);
    },
    mediaThumb: function(id, size){ return swatch('IMG ' + id, size || 480, size || 480); },
    localThumb: function(path, size){ return swatch('FILE', size || 480, size || 480); },
    stageMedia: function(){ return ''; },
    localVideoUrl: function(){ return window.__phDemoVideoUrl || ''; },
    mediaPath: function(id){ return '/demo/clip-' + id + '.mp4'; },
    videoThumbAsync: function(path, size){ setTimeout(function(){ if(window.__phVidThumb) window.__phVidThumb(path, swatch('VIDEO', size || 480, size || 480)); }, 30); },
    trimVideo: function(path, a, b, mute){ setTimeout(function(){ if(window.__phTrimDone) window.__phTrimDone(path); }, 30); },
    uploadMedia: function(){}, uploadPath: function(){},
    uploadPathTagged: function(path, mime, tag){
      setTimeout(function(){ if(window.__phUploadedTag) window.__phUploadedTag(tag, JSON.stringify({key: 'demo-up-' + Date.now().toString(36), type: mime || 'image/jpeg', size: 12000})); }, 40);
    },
    appVersion: function(){ return 'demo'; }
  };
})();
