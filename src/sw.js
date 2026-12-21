const CACHE = 'ph-__PH_BUILD__';
const MEDIA = 'ph-media-v1';
const SHELL = ['/', '/app.js', '/styles.css', '/manifest.webmanifest', '/icon-192.png', '/icon-512.png',
  '/ed-pen.png', '/ed-text.png', '/ed-sticker.png', '/ed-crop.png', '/ed-hd.png', '/ed-save.png', '/ed-close.png'];
self.addEventListener('install', e => {
  e.waitUntil(caches.open(CACHE).then(c => c.addAll(SHELL)).catch(()=>{}).then(() => self.skipWaiting()));
});
self.addEventListener('activate', e => {
  e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== CACHE && k !== MEDIA).map(k => caches.delete(k)))).then(() => self.clients.claim()));
});
/* media (images, voice notes, video, files) is kept on the phone: the same picture opens with no
   connection at all. Keyed by path, so a new login token still finds the saved copy. */
self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  if(e.request.method !== 'GET') return;
  if(url.pathname.startsWith('/api/media/')){
    e.respondWith((async () => {
      const cache = await caches.open(MEDIA);
      const hit = await cache.match(url.pathname);
      if(hit) return hit;
      try {
        const res = await fetch(e.request);
        if(res && res.ok){ try { await cache.put(url.pathname, res.clone()); } catch(err){} }
        return res;
      } catch(err){
        return new Response('', {status: 504});
      }
    })());
    return;
  }
  if(url.pathname.startsWith('/api/')) return;
  /* the page itself is fetched fresh every launch: a cached shell keeps an old screen for a whole
     launch after every deploy, and a screen whose markup changed then runs against new script */
  if(e.request.mode === 'navigate'){
    e.respondWith((async () => {
      const cache = await caches.open(CACHE);
      try {
        const res = await fetch(e.request);
        if(res && res.ok){ try { cache.put('/', res.clone()); } catch(err){} }
        return res;
      } catch(err){
        return (await cache.match('/')) || Response.error();
      }
    })());
    return;
  }
  /* script and style are asked for over the network first, and only fall back to the phone's copy
     when the network is gone. served cache-first they came back one launch late, so a deploy was
     live on the server while his phone was still running yesterday's script and reporting its bugs:
     a fix could not be measured and a bundle could not be trusted. pictures and fonts keep the
     cache-first path below, where being a launch behind costs nothing. */
  const CODE = ['/app.js', '/styles.css', '/ratchet.js', '/wordlist.js', '/vendor-qrcode.js', '/vendor-jsqr.js', '/demo.js'];
  if(CODE.indexOf(url.pathname) >= 0){
    e.respondWith((async () => {
      const cache = await caches.open(CACHE);
      try {
        const res = await fetch(e.request, {cache: 'no-cache'});
        if(res && res.ok){ try { cache.put(e.request, res.clone()); } catch(err){} }
        return res;
      } catch(err){
        return (await cache.match(e.request)) || Response.error();
      }
    })());
    return;
  }
  /* the shell is served from the phone at once and refreshed behind the screen: waiting for the
     network on every launch is what made the app take six seconds to show a screen */
  e.respondWith((async () => {
    const cache = await caches.open(CACHE);
    const hit = await cache.match(e.request);
    const net = fetch(e.request).then(res => {
      if(res && res.ok){ try { cache.put(e.request, res.clone()); } catch(err){} }
      return res;
    }).catch(() => null);
    if(hit){ e.waitUntil(net); return hit; }
    const res = await net;
    return res || (await cache.match('/')) || Response.error();
  })());
});
/* one notification for the whole unread run: the first one alerts, the rest update it in place.
   Nothing is posted while the app is on screen — he can already see it. */
self.addEventListener('push', e => {
  let d = {};
  try { d = e.data ? e.data.json() : {}; } catch(err){ d = {body: e.data ? e.data.text() : ''}; }
  e.waitUntil((async () => {
    /* a window is already open: it is told at once, so the message lands in the chat in the same
       breath as the notification instead of waiting for the next round of polling */
    try {
      const cls = await self.clients.matchAll({type: 'window', includeUncontrolled: true});
      for(const c of cls){ try { c.postMessage({ph: 'sync', at: Date.now()}); } catch(err){} }
      if (cls.some(c => c.focused)) return;
    } catch(err){}
    const tag = d.tag || 'ph-chat';
    let n = 1;
    try {
      const list = await self.registration.getNotifications({tag: tag});
      if (list && list.length) n = ((list[0].data && list[0].data.count) || 1) + 1;
    } catch(err){}
    const title = d.title || 'Phone Health';
    const body = n > 1 ? ('تنبيهات جديدة · ' + n) : (d.body || 'حالة الجهاز تحتاج انتباهك');
    await self.registration.showNotification(title, {
      body: body,
      icon: '/icon-192.png',
      badge: '/icon-192.png',
      tag: tag,
      renotify: n === 1,
      silent: n > 1,
      data: {url: d.url || '/', count: n}
    });
  })());
});
self.addEventListener('notificationclick', e => {
  e.notification.close();
  try { self.registration.getNotifications({tag: 'ph-chat'}).then(l => l.forEach(n => n.close())); } catch(err) {}
  e.waitUntil(self.clients.matchAll({type:'window', includeUncontrolled:true}).then(list => {
    for(const c of list){ if('focus' in c){ return c.focus(); } }
    return self.clients.openWindow('/');
  }));
});
